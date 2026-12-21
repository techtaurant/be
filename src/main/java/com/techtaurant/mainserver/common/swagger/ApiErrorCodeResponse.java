package com.techtaurant.mainserver.common.swagger;

import com.techtaurant.mainserver.common.status.StatusIfs;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.METHOD, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrorCodeResponse {
    Class<? extends StatusIfs> statusType();

    String[] values() default {};
}
