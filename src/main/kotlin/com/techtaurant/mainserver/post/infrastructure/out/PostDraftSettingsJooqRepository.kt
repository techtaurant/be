package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.PostDraftSettings.Companion.POST_DRAFT_SETTINGS
import com.techtaurant.mainserver.post.entity.PostDraftSettings
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class PostDraftSettingsJooqRepository(
    private val dsl: DSLContext,
) : PostDraftSettingsRepository {
    override fun findByPostId(postId: UUID): PostDraftSettings? =
        dsl.selectFrom(POST_DRAFT_SETTINGS)
            .where(POST_DRAFT_SETTINGS.POST_ID.eq(postId))
            .fetchOne { record ->
                PostDraftSettings(
                    postId = postId,
                    organizationId = record.organizationId,
                    categoryPath = record.categoryPath!!,
                    tagNames = record.tagNames!!.filterNotNull(),
                    coauthorIds = record.coauthorIds!!.filterNotNull(),
                    seriesId = record.seriesId,
                    newSeriesTitle = record.newSeriesTitle,
                    publishStatus = record.publishStatus!!,
                    attachmentIds = record.attachmentIds!!.filterNotNull(),
                )
            }

    override fun save(settings: PostDraftSettings) {
        dsl.insertInto(POST_DRAFT_SETTINGS)
            .set(POST_DRAFT_SETTINGS.POST_ID, settings.postId)
            .set(POST_DRAFT_SETTINGS.ORGANIZATION_ID, settings.organizationId)
            .set(POST_DRAFT_SETTINGS.CATEGORY_PATH, settings.categoryPath)
            .set(POST_DRAFT_SETTINGS.TAG_NAMES, settings.tagNames.toTypedArray())
            .set(POST_DRAFT_SETTINGS.COAUTHOR_IDS, settings.coauthorIds.toTypedArray())
            .set(POST_DRAFT_SETTINGS.SERIES_ID, settings.seriesId)
            .set(POST_DRAFT_SETTINGS.NEW_SERIES_TITLE, settings.newSeriesTitle)
            .set(POST_DRAFT_SETTINGS.PUBLISH_STATUS, settings.publishStatus)
            .set(POST_DRAFT_SETTINGS.ATTACHMENT_IDS, settings.attachmentIds.toTypedArray())
            .onConflict(POST_DRAFT_SETTINGS.POST_ID)
            .doUpdate()
            .setAllToExcluded()
            .execute()
    }

    override fun deleteByPostId(postId: UUID) {
        dsl.deleteFrom(POST_DRAFT_SETTINGS).where(POST_DRAFT_SETTINGS.POST_ID.eq(postId)).execute()
    }
}
