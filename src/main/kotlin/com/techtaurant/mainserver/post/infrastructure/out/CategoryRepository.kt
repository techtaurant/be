package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.entity.Category
import java.util.UUID

interface CategoryRepository {
    /**
     * 같은 path의 카테고리가 없으면 저장하고, 이미 있으면 있는 카테고리를 돌려준다.
     * 여러 요청이 같은 path를 동시에 저장해도 한 행만 만들어진다.
     */
    fun saveIfAbsent(category: Category): Category

    fun deleteAllInBatch()

    fun findByPath(path: String): Category?

    /**
     * 유저의 개인 글이 쓰는 카테고리와 그 상위 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    fun findByUserIdWithPostCount(userId: UUID): List<CategoryWithPostCountProjection>

    /**
     * 유저의 개인 글이 쓰는 카테고리 중 특정 path prefix로 시작하는 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    fun findByUserIdAndPathPrefixWithPostCount(
        userId: UUID,
        pathPrefix: String,
    ): List<CategoryWithPostCountProjection>

    /**
     * 조직 글이 쓰는 카테고리와 그 상위 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    fun findByOrganizationIdWithPostCount(organizationId: UUID): List<CategoryWithPostCountProjection>

    /**
     * 조직 글이 쓰는 카테고리 중 특정 path prefix로 시작하는 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    fun findByOrganizationIdAndPathPrefixWithPostCount(
        organizationId: UUID,
        pathPrefix: String,
    ): List<CategoryWithPostCountProjection>
}
