package com.techtaurant.mainserver.organization

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import org.jooq.DSLContext
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

// 조직 카테고리를 만드는 기능은 조직 글 작성(#244)에서 추가되므로, 그 전까지 테스트는 테이블에 직접 저장한다.
fun DSLContext.saveTestOrganizationCategory(
    organizationId: UUID,
    path: String,
    parentId: UUID? = null,
): UUID {
    val categoryId = UuidCreator.getTimeOrderedEpoch()
    val now = Instant.now().atOffset(ZoneOffset.UTC)
    insertInto(CATEGORIES)
        .set(CATEGORIES.ID, categoryId)
        .set(CATEGORIES.ORGANIZATION_ID, organizationId)
        .set(CATEGORIES.NAME, path.substringAfterLast("/"))
        .set(CATEGORIES.PATH, path)
        .set(CATEGORIES.DEPTH, path.split("/").size)
        .set(CATEGORIES.PARENT_ID, parentId)
        .set(CATEGORIES.CREATED_AT_UTC, now)
        .set(CATEGORIES.UPDATED_AT_UTC, now)
        .execute()
    return categoryId
}
