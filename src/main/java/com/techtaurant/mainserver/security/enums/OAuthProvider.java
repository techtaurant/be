package com.techtaurant.mainserver.security.enums;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum OAuthProvider {
    GOOGLE("google"),
    DEV_LOCAL("dev-local"),
    SYSTEM("system"),
    ;

    private final String registrationId;

    public String getRegistrationId() {
        return this.registrationId;
    }
}
