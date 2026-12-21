package com.techtaurant.mainserver.security.oauth.service;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.assertArg;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.oauth.CustomOAuth2User;
import com.techtaurant.mainserver.user.application.UserUniqueNameService;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

class CustomOAuth2UserServiceTest {
    private final UserRepository userRepository = strictMock(UserRepository.class);
    private final UserUniqueNameService userUniqueNameService = strictMock(UserUniqueNameService.class);
    private TestableCustomOAuth2UserService customOAuth2UserService;

    @BeforeEach
    void setUp() {
        customOAuth2UserService = new TestableCustomOAuth2UserService(userRepository, userUniqueNameService);
    }

    @Test
    @DisplayName("OAuth 신규 가입 시 유니크 닉네임 정책으로 사용자를 생성한다")
    void create_oauth_user_with_unique_name_policy() {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("sub", "google-sub-id");
        attributes.put("email", "tech@test.com");
        attributes.put("name", "중복닉네임");
        attributes.put("picture", "https://example.com/profile.png");
        User createdUser = User.builder()
                .name("randomname12")
                .email("tech@test.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("google-sub-id")
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.png")
                .build();
        OAuth2UserRequest request = createOAuth2UserRequest();

        customOAuth2UserService.oauth2User =
                new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_USER")), attributes, "sub");

        doReturn(null).when(userRepository).findByIdentifierAndProvider("google-sub-id", OAuthProvider.GOOGLE);
        doReturn(createdUser).when(userUniqueNameService).saveNewUser(any());

        CustomOAuth2User result = (CustomOAuth2User) customOAuth2UserService.loadUser(request);

        assertEquals(createdUser, result.getUser());
        assertEquals("randomname12", result.getName());
        verify(userUniqueNameService, times(1)).saveNewUser(assertArg(newUser -> {
            assertEquals("중복닉네임", newUser.getName());
            assertEquals("tech@test.com", newUser.getEmail());
        }));
    }

    private OAuth2UserRequest createOAuth2UserRequest() {
        ClientRegistration clientRegistration = ClientRegistration.withRegistrationId("google")
                .clientId("client-id")
                .clientSecret("client-secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .scope("openid", "profile", "email")
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .tokenUri("https://oauth2.googleapis.com/token")
                .userInfoUri("https://openidconnect.googleapis.com/v1/userinfo")
                .userNameAttributeName("sub")
                .clientName("Google")
                .build();

        OAuth2AccessToken accessToken = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "access-token",
                Instant.now(),
                Instant.now().plusSeconds(300));

        return new OAuth2UserRequest(clientRegistration, accessToken);
    }

    private static class TestableCustomOAuth2UserService extends CustomOAuth2UserService {
        private OAuth2User oauth2User;

        TestableCustomOAuth2UserService(UserRepository userRepository, UserUniqueNameService userUniqueNameService) {
            super(userRepository, userUniqueNameService);
        }

        @Override
        protected OAuth2User fetchOAuth2User(OAuth2UserRequest userRequest) {
            return oauth2User;
        }
    }
}
