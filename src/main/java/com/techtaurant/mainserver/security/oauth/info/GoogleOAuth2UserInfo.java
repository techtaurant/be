package com.techtaurant.mainserver.security.oauth.info;

import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class GoogleOAuth2UserInfo implements OAuth2UserInfo {
    private final Map<String, Object> attributes;

    @Override
    public String getId() {
        return Objects.requireNonNull((String) attributes.get("sub"));
    }

    @Override
    public String getEmail() {
        return Objects.requireNonNull((String) attributes.get("email"));
    }

    @Override
    public String getName() {
        return Objects.requireNonNull((String) attributes.get("name"));
    }

    @Override
    public String getProfileImageUrl() {
        return attributes.get("picture") instanceof String picture ? picture : "";
    }
}
