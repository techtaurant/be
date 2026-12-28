package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.PostCoauthors.Companion.POST_COAUTHORS
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class PostCoauthorJooqRepository(
    private val dsl: DSLContext,
) : PostCoauthorRepository {
    override fun saveCoauthors(
        postId: UUID,
        coauthorIds: Collection<UUID>,
    ): Int {
        if (coauthorIds.isEmpty()) {
            return 0
        }
        val designatedAt = Instant.now().atOffset(ZoneOffset.UTC)
        val rows = coauthorIds.map { coauthorId -> DSL.row(postId, coauthorId, designatedAt) }
        return dsl.insertInto(POST_COAUTHORS, POST_COAUTHORS.POST_ID, POST_COAUTHORS.USER_ID, POST_COAUTHORS.CREATED_AT_UTC)
            .valuesOfRows(rows)
            .onConflictDoNothing()
            .execute()
    }

    override fun deleteCoauthorsExcept(
        postId: UUID,
        keptCoauthorIds: Collection<UUID>,
    ): Int =
        dsl.deleteFrom(POST_COAUTHORS)
            .where(POST_COAUTHORS.POST_ID.eq(postId))
            .and(POST_COAUTHORS.USER_ID.notIn(keptCoauthorIds))
            .execute()

    override fun findCoauthorIdsByPostId(postId: UUID): List<UUID> =
        dsl.select(POST_COAUTHORS.USER_ID)
            .from(POST_COAUTHORS)
            .where(POST_COAUTHORS.POST_ID.eq(postId))
            .orderBy(POST_COAUTHORS.CREATED_AT_UTC, POST_COAUTHORS.USER_ID)
            .fetch(POST_COAUTHORS.USER_ID)
            .filterNotNull()

    override fun findCoauthorIdsByPostIds(postIds: Collection<UUID>): Map<UUID, List<UUID>> {
        if (postIds.isEmpty()) {
            return emptyMap()
        }
        return dsl.select(POST_COAUTHORS.POST_ID, POST_COAUTHORS.USER_ID)
            .from(POST_COAUTHORS)
            .where(POST_COAUTHORS.POST_ID.`in`(postIds))
            .orderBy(POST_COAUTHORS.CREATED_AT_UTC, POST_COAUTHORS.USER_ID)
            .fetch()
            .groupBy({ it.value1()!! }, { it.value2()!! })
    }

    override fun findPostIdsByCoauthorId(coauthorId: UUID): List<UUID> =
        dsl.select(POST_COAUTHORS.POST_ID)
            .from(POST_COAUTHORS)
            .where(POST_COAUTHORS.USER_ID.eq(coauthorId))
            .orderBy(POST_COAUTHORS.CREATED_AT_UTC.desc(), POST_COAUTHORS.POST_ID.desc())
            .fetch(POST_COAUTHORS.POST_ID)
            .filterNotNull()

    override fun findPostIdsByCoauthorIdAndPostIdIn(
        coauthorId: UUID,
        postIds: Collection<UUID>,
    ): List<UUID> {
        if (postIds.isEmpty()) {
            return emptyList()
        }
        return dsl.select(POST_COAUTHORS.POST_ID)
            .from(POST_COAUTHORS)
            .where(POST_COAUTHORS.USER_ID.eq(coauthorId))
            .and(POST_COAUTHORS.POST_ID.`in`(postIds))
            .fetch(POST_COAUTHORS.POST_ID)
            .filterNotNull()
    }
}
