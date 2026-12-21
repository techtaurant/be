package com.techtaurant.mainserver.security.oauth.service;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.oauth.CustomOAuth2User;
import com.techtaurant.mainserver.security.oauth.info.GoogleOAuth2UserInfo;
import com.techtaurant.mainserver.security.oauth.info.OAuth2UserInfo;
import com.techtaurant.mainserver.security.oauth.status.OAuthStatus;
import com.techtaurant.mainserver.user.application.UserUniqueNameService;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CustomOAuth2UserService extends DefaultOAuth2UserService {
    private final UserRepository userRepository;
    private final UserUniqueNameService userUniqueNameService;

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) {
        try {
            OAuth2User oAuth2User = fetchOAuth2User(userRequest);
            String registrationId = userRequest.getClientRegistration().getRegistrationId();

            OAuth2UserInfo oAuth2UserInfo = getOAuth2UserInfo(registrationId, oAuth2User.getAttributes());
            OAuthProvider provider = getOAuthProvider(registrationId);

            User existingUser = userRepository.findByIdentifierAndProvider(oAuth2UserInfo.getId(), provider);
            User user = existingUser != null ? existingUser : createUser(oAuth2UserInfo, provider);

            return new CustomOAuth2User(user, oAuth2User.getAttributes());
        } catch (Exception e) {
            System.out.println("OAuth2 loadUser failed - ClientRegistration: "
                    + userRequest.getClientRegistration().getRegistrationId());
            System.out.println("Exception: " + e.getMessage());
            System.out.println("Exception type: " + e.getClass().getSimpleName());
            e.printStackTrace();
            throw e;
        }
    }

    protected OAuth2User fetchOAuth2User(OAuth2UserRequest userRequest) {
        return super.loadUser(userRequest);
    }

    private OAuth2UserInfo getOAuth2UserInfo(String registrationId, Map<String, Object> attributes) {
        if (Objects.equals(registrationId, "google")) {
            return new GoogleOAuth2UserInfo(attributes);
        } else {
            throw new ApiException(OAuthStatus.OAUTH_PROVIDER_NOT_SUPPORTED);
        }
    }

    private OAuthProvider getOAuthProvider(String registrationId) {
        if (Objects.equals(registrationId, "google")) {
            return OAuthProvider.GOOGLE;
        } else {
            throw new ApiException(OAuthStatus.OAUTH_PROVIDER_NOT_SUPPORTED);
        }
    }

    private User createUser(OAuth2UserInfo userInfo, OAuthProvider provider) {
        return userUniqueNameService.saveNewUser(User.builder()
                .name(userInfo.getName())
                .email(userInfo.getEmail())
                .provider(provider)
                .identifier(userInfo.getId())
                .role(UserRole.USER)
                .profileImageUrl(userInfo.getProfileImageUrl())
                .build());
    }
}
