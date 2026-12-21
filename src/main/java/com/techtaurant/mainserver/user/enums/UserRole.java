package com.techtaurant.mainserver.user.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum UserRole {
    USER("ROLE_USER", "USER"),
    ADMIN("ROLE_ADMIN", "ADMIN"),
    COMPANY("ROLE_COMPANY", "COMPANY"),
    ;

    private final String key;
    private final String description;

    public static UserRole fromKey(String key) {
        for (UserRole role : values()) {
            if (role.key.equals(key)) {
                return role;
            }
        }
        return null;
    }
}
