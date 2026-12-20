package com.techtaurant.mainserver.post.enums;

import com.techtaurant.mainserver.common.status.StatusIfs;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@RequiredArgsConstructor
public enum TagStatus implements StatusIfs {
    TAG_COUNT_EXCEEDED(HttpStatus.BAD_REQUEST.value(), 2010, "태그는 최대 10개까지 설정할 수 있습니다"),
    ;

    private final int httpStatusCode;
    private final int customStatusCode;
    private final String description;

    @Override
    public int getHttpStatusCode() {
        return httpStatusCode;
    }

    @Override
    public int getCustomStatusCode() {
        return customStatusCode;
    }

    @Override
    public String getDescription() {
        return description;
    }
}
