package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.post.entity.TaggedContent
import org.jooq.DSLContext
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class LinkMergeService(
    private val dsl: DSLContext,
) {
    @Transactional(propagation = Propagation.MANDATORY)
    fun merge(
        keptLinkId: UUID,
        duplicateLinkId: UUID,
    ) {
        dsl.execute(
            """
            DELETE FROM link_like_log kept USING link_like_log moved
            WHERE kept.link_id = ? AND moved.link_id = ? AND kept.user_id = moved.user_id
              AND kept.updated_at_utc < moved.updated_at_utc
            """.trimIndent(),
            keptLinkId,
            duplicateLinkId,
        )
        dsl.execute(
            """
            UPDATE link_daily_stats kept
            SET view_count = kept.view_count + moved.view_count,
                like_count = kept.like_count + moved.like_count,
                save_count = kept.save_count + moved.save_count
            FROM link_daily_stats moved
            WHERE kept.link_id = ? AND moved.link_id = ? AND kept.stat_date = moved.stat_date
            """.trimIndent(),
            keptLinkId,
            duplicateLinkId,
        )
        for (table in listOf("user_links", "link_read_log", "link_like_log", "link_daily_stats")) {
            val key = if (table == "link_daily_stats") "stat_date" else "user_id"
            dsl.execute(
                """
                UPDATE $table moved SET link_id = ?
                WHERE moved.link_id = ? AND NOT EXISTS (
                    SELECT 1 FROM $table kept WHERE kept.link_id = ? AND kept.$key = moved.$key
                )
                """.trimIndent(),
                keptLinkId,
                duplicateLinkId,
                keptLinkId,
            )
        }
        dsl.execute("UPDATE link_view_log SET link_id = ? WHERE link_id = ?", keptLinkId, duplicateLinkId)
        dsl.execute("UPDATE messages SET link_id = ? WHERE link_id = ?", keptLinkId, duplicateLinkId)
        dsl.execute(
            """
            INSERT INTO link_tags (link_id, tag_id)
            SELECT ?, moved.tag_id FROM link_tags moved
            WHERE moved.link_id = ? AND NOT EXISTS (
                SELECT 1 FROM link_tags kept WHERE kept.link_id = ? AND kept.tag_id = moved.tag_id
            )
            ORDER BY moved.tag_id
            LIMIT (SELECT greatest(0, ? - count(*)) FROM link_tags WHERE link_id = ?)
            """.trimIndent(),
            keptLinkId,
            duplicateLinkId,
            keptLinkId,
            TaggedContent.MAX_TAG_COUNT,
            keptLinkId,
        )
        dsl.execute(
            """
            UPDATE links kept
            SET view_count = kept.view_count + moved.view_count,
                like_count = (SELECT coalesce(sum(CASE WHEN is_liked THEN 1 ELSE -1 END), 0)
                              FROM link_like_log WHERE link_id = kept.id),
                summary = CASE WHEN trim(kept.summary) = '' THEN moved.summary ELSE kept.summary END
            FROM links moved WHERE kept.id = ? AND moved.id = ?
            """.trimIndent(),
            keptLinkId,
            duplicateLinkId,
        )
        check(dsl.execute("DELETE FROM links WHERE id = ? AND canonical_url IS NULL", duplicateLinkId) == 1)
    }
}
