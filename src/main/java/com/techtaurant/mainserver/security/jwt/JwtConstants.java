package com.techtaurant.mainserver.security.jwt;

public final class JwtConstants {
    private JwtConstants() {}

    public static final String ACCESS_TOKEN_COOKIE = "accessToken";
    public static final String REFRESH_TOKEN_COOKIE = "refreshToken";

    public static final String ROLE_CLAIM = "role";
    public static final String PERMANENT_CLAIM = "permanent";
    public static final boolean EXPIRING_ACCESS_TOKEN_IS_PERMANENT = false;
    public static final boolean PERMANENT_ACCESS_TOKEN_IS_PERMANENT = true;

    public static final String TOKEN_HASH_ALGORITHM = "SHA-256";
}
