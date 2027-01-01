package com.techtaurant.mainserver.agent.infrastructure.out

import com.techtaurant.mainserver.agent.entity.ReviewDraft
import java.util.UUID

interface ReviewDraftRepository {
    fun countPendingByAuthorUserId(authorUserId: UUID): Int

    fun save(draft: ReviewDraft): UUID
}
