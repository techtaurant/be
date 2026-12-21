package com.techtaurant.mainserver.security.service;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.security.dto.DevTestLoginRequest;
import com.techtaurant.mainserver.security.dto.DevTestLoginResponse;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.infrastructure.out.RefreshTokenStore;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.application.UserUniqueNameService;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 개발 환경 전용 테스트 인증 서비스
 *
 * 테스트 사용자를 조회하거나 생성하고 JWT 토큰을 쿠키로 발급한다.
 * prod 프로파일과 app.environment=prod가 아닌 환경에서만 빈이 등록된다.
 */
@Service
@Profile("!prod")
@ConditionalOnExpression("!'${app.environment:dev}'.trim().equalsIgnoreCase('prod')")
@RequiredArgsConstructor
public class DevTestAuthService {
    private static final String DEV_PASSWORD_HASH = "$2b$10$HEy96.lKMAZS.qUQRbkcMOSeqqvR3pcZyIgPNzIT0kZuX/T7BgqLi";
    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();

    private final UserRepository userRepository;
    private final JwtTokenProvider jwtTokenProvider;
    private final CookieHelper cookieHelper;
    private final RefreshTokenStore refreshTokenStore;
    private final UserUniqueNameService userUniqueNameService;

    /**
     * 테스트 사용자 인증 및 JWT 토큰 발급
     *
     * @param request 테스트 로그인 요청 (identifier + password)
     * @param response JWT 토큰 쿠키를 설정할 HTTP 응답
     * @return 발급된 JWT 토큰 정보
     * @throws ApiException password가 일치하지 않는 경우
     */
    @Transactional
    public DevTestLoginResponse execute(
            DevTestLoginRequest request, HttpServletRequest httpRequest, HttpServletResponse response) {
        validatePassword(request.getPassword());

        User user = findOrCreateTestUser(request);
        UUID userId = user.getId();
        if (userId == null) {
            throw new ApiException(DefaultStatus.SERVER_ERROR, "테스트 사용자 ID가 없습니다");
        }

        String accessToken = jwtTokenProvider.createAccessToken(userId, user.getRole());
        String refreshToken = jwtTokenProvider.createRefreshToken(userId);

        refreshTokenStore.save(userId, refreshToken);

        cookieHelper.addAuthCookie(httpRequest, response, JwtConstants.ACCESS_TOKEN_COOKIE, accessToken);
        cookieHelper.addAuthCookie(httpRequest, response, JwtConstants.REFRESH_TOKEN_COOKIE, refreshToken);

        return DevTestLoginResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .build();
    }

    private void validatePassword(String password) {
        if (!PASSWORD_ENCODER.matches(password, DEV_PASSWORD_HASH)) {
            throw new ApiException(DefaultStatus.BAD_REQUEST, "개발 환경 비밀번호가 일치하지 않습니다");
        }
    }

    private User findOrCreateTestUser(DevTestLoginRequest request) {
        User existingUser =
                userRepository.findByIdentifierAndProvider(request.getIdentifier(), OAuthProvider.DEV_LOCAL);
        if (existingUser != null) {
            existingUser.setRole(request.getRole());
            return userRepository.save(existingUser);
        }

        return userUniqueNameService.saveNewUser(User.builder()
                .name(request.getIdentifier())
                .email(request.getIdentifier() + "@dev.local")
                .provider(OAuthProvider.DEV_LOCAL)
                .identifier(request.getIdentifier())
                .role(request.getRole())
                .profileImageUrl("")
                .build());
    }
}
