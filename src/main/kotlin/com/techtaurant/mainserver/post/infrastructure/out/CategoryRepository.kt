package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.user.entity.User
import java.util.UUID

interface CategoryRepository {
    fun save(category: Category): Category

    fun deleteAllInBatch()

    fun findByUserAndPath(
        user: User,
        path: String,
    ): Category?

    fun findByOrganizationIdAndPath(
        organizationId: UUID,
        path: String,
    ): Category?

    /**
     * 유저의 전체 카테고리 조회
     */
    fun findByUserId(userId: UUID): List<Category>

    /**
     * 유저의 특정 path prefix로 시작하는 카테고리 조회
     * Native query + LIKE 'prefix%' 패턴으로 B-tree 인덱스(idx_category_user_path_prefix) 활용
     */
    fun findByUserIdAndPathPrefix(
        userId: UUID,
        pathPrefix: String,
    ): List<Category>

    /**
     * 유저의 전체 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    fun findByUserIdWithPostCount(
        userId: UUID,
        viewerId: UUID?,
    ): List<CategoryWithPostCountProjection>

    /**
     * 유저의 특정 path prefix로 시작하는 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    fun findByUserIdAndPathPrefixWithPostCount(
        userId: UUID,
        pathPrefix: String,
        viewerId: UUID?,
    ): List<CategoryWithPostCountProjection>

    /**
     * 조직의 전체 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    fun findByOrganizationIdWithPostCount(
        organizationId: UUID,
        viewerId: UUID?,
    ): List<CategoryWithPostCountProjection>

    /**
     * 조직의 특정 path prefix로 시작하는 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    fun findByOrganizationIdAndPathPrefixWithPostCount(
        organizationId: UUID,
        pathPrefix: String,
        viewerId: UUID?,
    ): List<CategoryWithPostCountProjection>
}
