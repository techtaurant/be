package com.techtaurant.mainserver.security.service;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.assertArg;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.security.dto.DevTestLoginRequest;
import com.techtaurant.mainserver.security.dto.DevTestLoginResponse;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.infrastructure.out.RefreshTokenStore;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.application.UserUniqueNameService;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DevTestAuthServiceTest {
    private final UserRepository userRepository = strictMock(UserRepository.class);
    private final JwtTokenProvider jwtTokenProvider = strictMock(JwtTokenProvider.class);
    private final CookieHelper cookieHelper = mock(CookieHelper.class);
    private final RefreshTokenStore refreshTokenStore = mock(RefreshTokenStore.class);
    private final UserUniqueNameService userUniqueNameService = strictMock(UserUniqueNameService.class);
    private DevTestAuthService devTestAuthService;

    @BeforeEach
    void setUp() {
        devTestAuthService = new DevTestAuthService(
                userRepository, jwtTokenProvider, cookieHelper, refreshTokenStore, userUniqueNameService);
    }

    @Test
    @DisplayName("dev 테스트 사용자가 없으면 유니크 닉네임 정책으로 새 사용자를 생성한다")
    void create_dev_test_user_with_unique_name_policy() {
        String identifier = "dev-user";
        DevTestLoginRequest request = DevTestLoginRequest.builder()
                .identifier(identifier)
                .password("dev-password")
                .role(UserRole.ADMIN)
                .build();
        HttpServletRequest httpRequest = strictMock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        UUID userId = UUID.randomUUID();
        User createdUser = User.builder()
                .name("generatedname")
                .email(identifier + "@dev.local")
                .provider(OAuthProvider.DEV_LOCAL)
                .identifier(identifier)
                .role(UserRole.ADMIN)
                .profileImageUrl("")
                .build();
        createdUser.setId(userId);

        doReturn(null).when(userRepository).findByIdentifierAndProvider(identifier, OAuthProvider.DEV_LOCAL);
        doReturn(createdUser).when(userUniqueNameService).saveNewUser(any());
        doReturn("access-token").when(jwtTokenProvider).createAccessToken(userId, UserRole.ADMIN);
        doReturn("refresh-token").when(jwtTokenProvider).createRefreshToken(userId);

        DevTestLoginResponse result = devTestAuthService.execute(request, httpRequest, response);

        assertEquals("access-token", result.getAccessToken());
        assertEquals("refresh-token", result.getRefreshToken());
        verify(userUniqueNameService, times(1)).saveNewUser(assertArg(newUser -> {
            assertEquals(identifier, newUser.getName());
            assertEquals(identifier + "@dev.local", newUser.getEmail());
            assertEquals(UserRole.ADMIN, newUser.getRole());
        }));
        verify(cookieHelper, atLeastOnce())
                .addAuthCookie(httpRequest, response, JwtConstants.ACCESS_TOKEN_COOKIE, "access-token");
        verify(cookieHelper, atLeastOnce())
                .addAuthCookie(httpRequest, response, JwtConstants.REFRESH_TOKEN_COOKIE, "refresh-token");
        verify(refreshTokenStore, atLeastOnce()).save(userId, "refresh-token");
    }

    @Test
    @DisplayName("기존 dev 테스트 사용자는 요청한 권한으로 갱신한다")
    void update_existing_dev_test_user_role() {
        String identifier = "existing-user";
        DevTestLoginRequest request = DevTestLoginRequest.builder()
                .identifier(identifier)
                .password("dev-password")
                .role(UserRole.ADMIN)
                .build();
        HttpServletRequest httpRequest = strictMock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        UUID userId = UUID.randomUUID();
        User existingUser = User.builder()
                .name(identifier)
                .email(identifier + "@dev.local")
                .provider(OAuthProvider.DEV_LOCAL)
                .identifier(identifier)
                .role(UserRole.USER)
                .profileImageUrl("")
                .build();
        existingUser.setId(userId);

        doReturn(existingUser).when(userRepository).findByIdentifierAndProvider(identifier, OAuthProvider.DEV_LOCAL);
        doReturn(existingUser).when(userRepository).save(existingUser);
        doReturn("access-token").when(jwtTokenProvider).createAccessToken(userId, UserRole.ADMIN);
        doReturn("refresh-token").when(jwtTokenProvider).createRefreshToken(userId);

        DevTestLoginResponse result = devTestAuthService.execute(request, httpRequest, response);

        assertEquals(UserRole.ADMIN, existingUser.getRole());
        assertEquals("access-token", result.getAccessToken());
        assertEquals("refresh-token", result.getRefreshToken());
        verify(userUniqueNameService, never()).saveNewUser(any());
        // jOOQ save는 dirty checking이 없어 명시 저장이 없으면 권한 변경이 유실된다
        verify(userRepository, atLeastOnce()).save(existingUser);
    }
}
