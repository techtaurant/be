package com.techtaurant.mainserver.security.jwt;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "jwt")
@Value
@Builder(toBuilder = true)
public class JwtProperties {
    @NonNull
    String secret;

    @Builder.Default
    long accessTokenExpireMs = 3600000L;

    @Builder.Default
    long refreshTokenExpireMs = 604800000L;

    private JwtProperties(
            @NonNull String secret,
            @DefaultValue("3600000") long accessTokenExpireMs,
            @DefaultValue("604800000") long refreshTokenExpireMs) {
        this.secret = secret;
        this.accessTokenExpireMs = accessTokenExpireMs;
        this.refreshTokenExpireMs = refreshTokenExpireMs;
    }
}
