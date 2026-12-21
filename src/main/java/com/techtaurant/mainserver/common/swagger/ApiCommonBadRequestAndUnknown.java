package com.techtaurant.mainserver.common.swagger;

import com.techtaurant.mainserver.common.status.DefaultStatus;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@ApiErrorCodeResponses({
    @ApiErrorCodeResponse(
            statusType = DefaultStatus.class,
            values = {"BAD_REQUEST", "UNKNOWN_EXCEPTION"}),
})
public @interface ApiCommonBadRequestAndUnknown {}
