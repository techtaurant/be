package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.entity.PostDraftSettings

interface PostDraftSettingsRepository {
    fun save(settings: PostDraftSettings)
}
