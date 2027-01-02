package com.techtaurant.mainserver.agent.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.agent.entity.ReviewDraft
import com.techtaurant.mainserver.agent.enums.ReviewDraftStatus
import com.techtaurant.mainserver.jooq.tables.ReviewDraftTags.Companion.REVIEW_DRAFT_TAGS
import com.techtaurant.mainserver.jooq.tables.ReviewDrafts.Companion.REVIEW_DRAFTS
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.ZoneOffset
import java.util.UUID

@Repository
class ReviewDraftJooqRepository(
    private val dsl: DSLContext,
) : ReviewDraftRepository {
    override fun countPendingByAuthorUserId(authorUserId: UUID): Int =
        dsl.fetchCount(
            REVIEW_DRAFTS,
            REVIEW_DRAFTS.AUTHOR_USER_ID.eq(authorUserId).and(REVIEW_DRAFTS.STATUS.eq(ReviewDraftStatus.PENDING)),
        )

    @Transactional
    override fun save(draft: ReviewDraft): UUID {
        val id = draft.id ?: UuidCreator.getTimeOrderedEpoch()
        dsl.insertInto(REVIEW_DRAFTS)
            .set(REVIEW_DRAFTS.ID, id)
            .set(REVIEW_DRAFTS.AUTHOR_USER_ID, draft.authorUserId)
            .set(REVIEW_DRAFTS.AGENT_TOKEN_ID, draft.agentTokenId)
            .set(REVIEW_DRAFTS.TITLE, draft.title)
            .set(REVIEW_DRAFTS.SUBTITLE, draft.subtitle)
            .set(REVIEW_DRAFTS.CONTENT, draft.content)
            .set(REVIEW_DRAFTS.CATEGORY_PATH, draft.categoryPath)
            .set(REVIEW_DRAFTS.STATUS, ReviewDraftStatus.PENDING)
            .set(REVIEW_DRAFTS.CREATED_AT_UTC, draft.createdAt.atOffset(ZoneOffset.UTC))
            .set(REVIEW_DRAFTS.UPDATED_AT_UTC, draft.updatedAt.atOffset(ZoneOffset.UTC))
            .execute()
        dsl.insertInto(REVIEW_DRAFT_TAGS, REVIEW_DRAFT_TAGS.REVIEW_DRAFT_ID, REVIEW_DRAFT_TAGS.NAME, REVIEW_DRAFT_TAGS.POSITION)
            .valuesOfRows(draft.tags.mapIndexed { position, name -> DSL.row(id, name, position.toShort()) })
            .execute()
        return id
    }
}
