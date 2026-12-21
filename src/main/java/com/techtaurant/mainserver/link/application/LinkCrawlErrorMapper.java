package com.techtaurant.mainserver.link.application;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.common.status.DefaultStatus;

public final class LinkCrawlErrorMapper {
    private LinkCrawlErrorMapper() {}

    static int toLinkCrawlErrorStatusCode(Throwable throwable) {
        if (throwable instanceof ApiException apiException) {
            return apiException.getStatus().getCustomStatusCode();
        } else {
            return DefaultStatus.UNKNOWN_EXCEPTION.getCustomStatusCode();
        }
    }

    static String toLinkCrawlErrorMessage(Throwable throwable) {
        if (throwable instanceof ApiException apiException) {
            return apiException.getDetail();
        } else {
            String message = throwable.getMessage();
            return message == null ? throwable.getClass().getSimpleName() : message;
        }
    }

    static ApiException toApiException(Exception exception) {
        if (exception instanceof ApiException apiException) {
            return apiException;
        } else {
            String message = exception.getMessage();
            return new ApiException(
                    DefaultStatus.UNKNOWN_EXCEPTION,
                    exception,
                    message == null ? DefaultStatus.UNKNOWN_EXCEPTION.getDescription() : message);
        }
    }
}
