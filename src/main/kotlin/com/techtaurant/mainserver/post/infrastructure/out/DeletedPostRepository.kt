package com.techtaurant.mainserver.post.infrastructure.out

import java.time.Instant
import java.util.UUID

interface DeletedPostRepository {
    fun save(
        postId: UUID,
        deletedAt: Instant,
    )

    fun existsByPostId(postId: UUID): Boolean
}
