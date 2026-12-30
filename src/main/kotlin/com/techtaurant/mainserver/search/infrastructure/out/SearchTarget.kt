package com.techtaurant.mainserver.search.infrastructure.out

import com.techtaurant.mainserver.search.dto.SearchKeyword
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Table
import java.time.OffsetDateTime
import java.util.UUID

class SearchTarget(
    val table: Table<*>,
    val idField: Field<UUID?>,
    val createdAtField: Field<OffsetDateTime?>,
    val nameFields: List<Field<String?>>,
    val otherMatchCondition: (DSLContext, SearchKeyword) -> Condition,
    val visibilityCondition: Condition,
)
