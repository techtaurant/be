package com.techtaurant.mainserver.common.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;

/**
 * 돌려줄 데이터가 없는 응답의 data 자리에 넣는 값이다. JSON으로는 빈 객체({})가 된다.
 *
 * Kotlin의 Unit을 data로 넣던 응답과 같은 본문, 같은 OpenAPI 스키마 이름(ApiResponseUnit)을 유지한다.
 * 속성이 없는 타입은 Jackson이 직렬화를 거부하므로 {@code @JsonSerialize}로 직렬화 대상임을 밝힌다.
 */
@JsonSerialize
public final class Unit {
    public static final Unit INSTANCE = new Unit();

    private Unit() {}
}
