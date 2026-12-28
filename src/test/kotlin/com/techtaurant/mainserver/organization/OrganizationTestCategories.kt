package com.techtaurant.mainserver.organization

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import org.jooq.DSLContext
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

// 조직 카테고리 조회 테스트가 글 작성 경로를 거치지 않고 원하는 카테고리 트리를 바로 만들도록 테이블에 직접 저장한다.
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
