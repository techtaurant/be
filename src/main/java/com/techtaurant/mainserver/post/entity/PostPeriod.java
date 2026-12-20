package com.techtaurant.mainserver.post.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 게시물 조회 기간 필터
 */
@Getter
@RequiredArgsConstructor
public enum PostPeriod {
    WEEK(7),
    MONTH(30),
    YEAR(365),
    ALL(null),
    ;

    /** 필터링할 일수 (null이면 전체 기간) */
    private final Integer days;

    public static PostPeriod fromString(String value) {
        for (PostPeriod period : values()) {
            if (period.name().equalsIgnoreCase(value)) {
                return period;
            }
        }
        return ALL;
    }
}
