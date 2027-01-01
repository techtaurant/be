package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.entity.PostDraftSettings
import java.util.UUID

interface PostDraftSettingsRepository {
    fun save(settings: PostDraftSettings)

    fun deleteByPostId(postId: UUID)
}
