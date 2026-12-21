package com.techtaurant.mainserver.common.status;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@RequiredArgsConstructor
public enum DefaultStatus implements StatusIfs {
    OK(200, 200, "OK"),
    CREATED(201, 201, "Created"),
    BAD_REQUEST(400, 400, "Wrong Request"),
    NOT_FOUND(404, 404, "Not Found"),
    SERVER_ERROR(500, 500, "Server Error"),
    UNKNOWN_EXCEPTION(500, 998, "Unknown exception occurred"),

    // 제일 마지막에
    UNDEFINED_STATUS(HttpStatus.INTERNAL_SERVER_ERROR.value(), 999, "Undefined status occurred"),
    ;

    private final int httpStatusCode;
    private final int customStatusCode;
    private final String description;

    @Override
    public int getHttpStatusCode() {
        return this.httpStatusCode;
    }

    @Override
    public int getCustomStatusCode() {
        return this.customStatusCode;
    }

    @Override
    public String getDescription() {
        return this.description;
    }
}
