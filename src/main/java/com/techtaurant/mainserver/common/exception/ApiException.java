package com.techtaurant.mainserver.common.exception;

import com.techtaurant.mainserver.common.status.StatusIfs;
import lombok.Getter;

@Getter
public class ApiException extends RuntimeException implements ApiExceptionIfs {
    private final StatusIfs status;
    private final String detail;

    public ApiException(StatusIfs statusCode) {
        super(statusCode.getDescription());
        this.status = statusCode;
        this.detail = statusCode.getDescription();
    }

    /**
     * 세부적인 에러 메시지를 전달할 수 있는 생성자
     */
    public ApiException(StatusIfs statusCode, String detail) {
        super(detail);
        this.status = statusCode;
        this.detail = detail;
    }

    public ApiException(StatusIfs statusCode, Throwable throwable) {
        super(throwable);
        this.status = statusCode;
        this.detail = statusCode.getDescription();
    }

    public ApiException(StatusIfs statusCode, Throwable throwable, String detail) {
        super(throwable);
        this.status = statusCode;
        this.detail = detail;
    }
}
