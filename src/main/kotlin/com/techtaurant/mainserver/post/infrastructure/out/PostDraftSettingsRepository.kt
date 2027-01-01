package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.entity.PostDraftSettings
import java.util.UUID

interface PostDraftSettingsRepository {
    fun findByPostId(postId: UUID): PostDraftSettings?

    fun save(settings: PostDraftSettings)

    fun deleteByPostId(postId: UUID)
}
