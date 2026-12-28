package com.techtaurant.mainserver.post.dto

import java.util.UUID

data class PostForMessageSummary(
    val id: UUID,
    val title: String,
    val subtitle: String?,
    val organizationId: UUID?,
    val categoryPath: String?,
    val thumbnailImage: UUID?,
    val contentPreview: String,
    val characterCount: Int,
    val referencedAttachmentIds: List<UUID>,
)
