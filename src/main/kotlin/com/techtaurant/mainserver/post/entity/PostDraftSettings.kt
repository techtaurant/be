package com.techtaurant.mainserver.post.entity

import com.techtaurant.mainserver.post.enums.PostStatusEnum
import java.util.UUID

class PostDraftSettings(
    val postId: UUID,
    val organizationId: UUID?,
    val categoryPath: String,
    val tagNames: List<String>,
    val coauthorIds: List<UUID>,
    val seriesId: UUID?,
    val newSeriesTitle: String?,
    val publishStatus: PostStatusEnum,
    val attachmentIds: List<UUID>,
)
