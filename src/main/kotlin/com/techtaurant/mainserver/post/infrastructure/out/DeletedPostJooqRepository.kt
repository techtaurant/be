package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.DeletedPosts.Companion.DELETED_POSTS
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class DeletedPostJooqRepository(
    private val dsl: DSLContext,
) : DeletedPostRepository {
    override fun save(
        postId: UUID,
        deletedAt: Instant,
    ) {
        dsl.insertInto(DELETED_POSTS)
            .set(DELETED_POSTS.POST_ID, postId)
            .set(DELETED_POSTS.DELETED_AT_UTC, deletedAt.atOffset(ZoneOffset.UTC))
            .execute()
    }

    override fun existsByPostId(postId: UUID): Boolean = dsl.fetchExists(DELETED_POSTS, DELETED_POSTS.POST_ID.eq(postId))
}
