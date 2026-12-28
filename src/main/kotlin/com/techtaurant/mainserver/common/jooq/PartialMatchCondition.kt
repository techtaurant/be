package com.techtaurant.mainserver.common.jooq

import org.jooq.Condition
import org.jooq.Field
import org.jooq.impl.DSL

const val LIKE_ESCAPE_CHAR = '\\'

// pg_bigm 색인은 lower(칸) LIKE 식에만 쓰이고, likeIgnoreCase가 만드는 ILIKE에는 쓰이지 않는다.
fun containsIgnoreCase(
    field: Field<String?>,
    keyword: String,
): Condition = DSL.lower(field).like("%${escapeLikeWildcards(keyword.lowercase())}%", LIKE_ESCAPE_CHAR)

// 역슬래시를 먼저 바꿔야 이중 이스케이프를 피한다.
fun escapeLikeWildcards(keyword: String): String =
    keyword.replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")
