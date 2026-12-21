package com.techtaurant.mainserver.link.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 공개 링크 조회 기간 필터
 *
 * PUBLISHED 정렬에서는 링크 생성일 필터를, LIKE/SAVE 정렬에서는 일별 집계 윈도우를 결정합니다.
 */
@Getter
@RequiredArgsConstructor
public enum LinkPeriod {
    WEEK(7),
    MONTH(30),
    YEAR(365),
    ALL(null),
    ;

    /** 필터링할 일수 (null이면 전체 기간) */
    private final Integer days;

    public static LinkPeriod fromString(String value) {
        for (LinkPeriod period : values()) {
            if (period.name().equalsIgnoreCase(value)) {
                return period;
            }
        }
        return ALL;
    }
}
