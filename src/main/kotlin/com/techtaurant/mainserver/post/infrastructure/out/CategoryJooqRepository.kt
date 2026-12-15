package com.techtaurant.mainserver.post.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.records.CategoriesRecord
import com.techtaurant.mainserver.post.entity.Category
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.jooq.impl.SQLDataType
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class CategoryJooqRepository(
    private val dsl: DSLContext,
) : CategoryRepository {
    override fun saveIfAbsent(category: Category): Category {
        val id = category.id ?: UuidCreator.getTimeOrderedEpoch()
        val now = Instant.now()
        val insertedCount =
            dsl.insertInto(CATEGORIES)
                .set(CATEGORIES.ID, id)
                .set(CATEGORIES.NAME, category.name)
                .set(CATEGORIES.PATH, category.path)
                .set(CATEGORIES.DEPTH, category.depth)
                .set(CATEGORIES.PARENT_ID, category.parent?.id)
                .set(CATEGORIES.CREATED_AT_UTC, category.createdAt.atOffset(ZoneOffset.UTC))
                .set(CATEGORIES.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .onConflict(CATEGORIES.PATH)
                .doNothing()
                .execute()
        if (insertedCount == 0) {
            return requireNotNull(findByPath(category.path))
        }

        category.id = id
        category.updatedAt = now
        return category
    }

    override fun deleteAllInBatch() {
        dsl.deleteFrom(CATEGORIES).execute()
    }

    override fun findByPath(path: String): Category? = dsl.selectFrom(CATEGORIES).where(CATEGORIES.PATH.eq(path)).fetchOne()?.toCategory()

    override fun findByUserIdWithPostCount(userId: UUID): List<CategoryWithPostCountProjection> =
        fetchCategoryCounts(personalPostsOf(userId))

    override fun findByUserIdAndPathPrefixWithPostCount(
        userId: UUID,
        pathPrefix: String,
    ): List<CategoryWithPostCountProjection> = fetchCategoryCounts(personalPostsOf(userId), CATEGORIES.PATH.like("$pathPrefix%"))

    override fun findByOrganizationIdWithPostCount(organizationId: UUID): List<CategoryWithPostCountProjection> =
        fetchCategoryCounts(POSTS.ORGANIZATION_ID.eq(organizationId))

    override fun findByOrganizationIdAndPathPrefixWithPostCount(
        organizationId: UUID,
        pathPrefix: String,
    ): List<CategoryWithPostCountProjection> =
        fetchCategoryCounts(POSTS.ORGANIZATION_ID.eq(organizationId), CATEGORIES.PATH.like("$pathPrefix%"))

    private fun personalPostsOf(userId: UUID): Condition = POSTS.AUTHOR_ID.eq(userId).and(POSTS.ORGANIZATION_ID.isNull)

    // 글이 놓인 카테고리마다 글 수를 세고, 부모를 따라 올라가며 같은 글 수를 상위 카테고리에도 더한다.
    private fun fetchCategoryCounts(
        postCondition: Condition,
        categoryCondition: Condition = DSL.noCondition(),
    ): List<CategoryWithPostCountProjection> {
        val postCounts = DSL.name("category_post_counts")
        val countedCategoryId = DSL.field(postCounts.append("category_id"), SQLDataType.UUID)
        val countedPosts = DSL.field(postCounts.append("post_count"), SQLDataType.BIGINT)
        val directCounts =
            DSL.select(POSTS.CATEGORY_ID, DSL.count().cast(SQLDataType.BIGINT))
                .from(POSTS)
                .where(postCondition.and(POSTS.CATEGORY_ID.isNotNull))
                .groupBy(POSTS.CATEGORY_ID)
        val ancestorCounts =
            DSL.select(CATEGORIES.PARENT_ID, countedPosts)
                .from(DSL.table(postCounts))
                .join(CATEGORIES).on(CATEGORIES.ID.eq(countedCategoryId))
                .where(CATEGORIES.PARENT_ID.isNotNull)
        val categoryPostCounts = postCounts.fields("category_id", "post_count").`as`(directCounts.unionAll(ancestorCounts))
        val totalPostCount = DSL.sum(countedPosts).cast(SQLDataType.BIGINT)

        return dsl.withRecursive(categoryPostCounts)
            .select(CATEGORIES.ID, CATEGORIES.NAME, CATEGORIES.PATH, CATEGORIES.DEPTH, CATEGORIES.PARENT_ID, totalPostCount)
            .from(categoryPostCounts)
            .join(CATEGORIES).on(CATEGORIES.ID.eq(countedCategoryId))
            .where(categoryCondition)
            .groupBy(CATEGORIES.ID, CATEGORIES.NAME, CATEGORIES.PATH, CATEGORIES.DEPTH, CATEGORIES.PARENT_ID)
            .orderBy(CATEGORIES.DEPTH.asc(), CATEGORIES.NAME.asc())
            .fetch { record ->
                CategoryPostCount(
                    id = requireNotNull(record[CATEGORIES.ID]),
                    name = requireNotNull(record[CATEGORIES.NAME]),
                    path = requireNotNull(record[CATEGORIES.PATH]),
                    depth = requireNotNull(record[CATEGORIES.DEPTH]),
                    parentId = record[CATEGORIES.PARENT_ID],
                    postCount = requireNotNull(record[totalPostCount]),
                )
            }
    }

    private fun CategoriesRecord.toCategory(): Category =
        Category(requireNotNull(name), requireNotNull(path), requireNotNull(depth)).apply {
            id = requireNotNull(this@toCategory.id)
            parent = parentId?.let { parentId -> Category("", "", 1).apply { id = parentId } }
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private data class CategoryPostCount(
        private val id: UUID,
        private val name: String,
        private val path: String,
        private val depth: Int,
        private val parentId: UUID?,
        private val postCount: Long,
    ) : CategoryWithPostCountProjection {
        override fun getId(): UUID = id

        override fun getName(): String = name

        override fun getPath(): String = path

        override fun getDepth(): Int = depth

        override fun getParentId(): UUID? = parentId

        override fun getPostCount(): Long = postCount
    }
}
