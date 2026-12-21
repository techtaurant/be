package com.techtaurant.mainserver.security.config;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "cookie")
@Value
@Builder(toBuilder = true)
public class CookieProperties {
    boolean secure;

    @Builder.Default
    boolean httpOnly = true;

    @Builder.Default
    @NonNull
    String sameSite = "None";

    @Builder.Default
    @NonNull
    String path = "/";

    private CookieProperties(
            @DefaultValue("false") boolean secure,
            @DefaultValue("true") boolean httpOnly,
            @NonNull @DefaultValue("None") String sameSite,
            @NonNull @DefaultValue("/") String path) {
        this.secure = secure;
        this.httpOnly = httpOnly;
        this.sameSite = sameSite;
        this.path = path;
    }
}
