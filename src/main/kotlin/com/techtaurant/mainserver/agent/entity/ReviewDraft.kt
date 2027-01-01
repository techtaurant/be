package com.techtaurant.mainserver.agent.entity

import com.techtaurant.mainserver.common.base.EntityBase
import java.util.UUID

class ReviewDraft(
    val authorUserId: UUID,
    val agentTokenId: UUID,
    val title: String,
    val content: String,
    val tags: List<String>,
    val subtitle: String? = null,
    val categoryPath: String? = null,
) : EntityBase() {
    companion object {
        const val MAX_TITLE_LENGTH = 200
        const val MAX_CONTENT_LENGTH = 100_000
        const val MAX_CATEGORY_NAME_LENGTH = 30
        const val MAX_CATEGORY_PATH_LENGTH = 500
    }
}
