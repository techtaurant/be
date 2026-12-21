package com.techtaurant.mainserver.common.swagger;

import com.techtaurant.mainserver.comment.enums.CommentStatus;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import com.techtaurant.mainserver.security.oauth.status.OAuthStatus;
import com.techtaurant.mainserver.user.enums.UserStatus;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrorResponses {
    CommentStatus[] comments() default {};

    DefaultStatus[] defaults() default {};

    JwtStatus[] jwts() default {};

    OAuthStatus[] oauths() default {};

    PostStatus[] posts() default {};

    UserStatus[] users() default {};

    boolean includeAuthenticationErrors() default false;

    boolean includeValidationError() default false;
}
