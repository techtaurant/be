package com.techtaurant.mainserver.common.jooq;

import org.jooq.Field;
import org.jooq.impl.DSL;

public final class PostgresEnumValue {
    private PostgresEnumValue() {}

    /**
     * PostgreSQL 네이티브 ENUM 컬럼에 쓰거나 비교할 값을 그 ENUM 타입으로 캐스팅한다.
     *
     * jOOQ 생성 코드는 ENUM 컬럼을 VARCHAR로 다루므로, 값을 그대로 바인딩하면 PostgreSQL이 character varying 값의 대입과 비교를 거부한다.
     * 컬럼을 문자열로 캐스팅하지 않고 값을 ENUM으로 캐스팅해야 그 컬럼의 인덱스를 그대로 쓸 수 있다.
     */
    public static Field<String> postgresEnumValue(String typeName, Enum<?> value) {
        return DSL.field("cast({0} as " + typeName + ")", String.class, DSL.value(value.name()));
    }
}
