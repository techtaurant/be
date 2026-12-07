package com.techtaurant.mainserver.common.jooq

import org.jooq.Field
import org.jooq.impl.DSL

/**
 * PostgreSQL 네이티브 ENUM 컬럼에 쓰거나 비교할 값을 그 ENUM 타입으로 캐스팅한다.
 *
 * jOOQ 생성 코드는 ENUM 컬럼을 VARCHAR로 다루므로, 값을 그대로 바인딩하면 PostgreSQL이 character varying 값의 대입과 비교를 거부한다.
 * 컬럼을 문자열로 캐스팅하지 않고 값을 ENUM으로 캐스팅해야 그 컬럼의 인덱스를 그대로 쓸 수 있다.
 */
fun postgresEnumValue(
    typeName: String,
    value: Enum<*>,
): Field<String?> = DSL.field("cast({0} as $typeName)", String::class.java, DSL.value(value.name))
