package com.techtaurant.mainserver.link.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.LinkDailyStats.Companion.LINK_DAILY_STATS
import com.techtaurant.mainserver.jooq.tables.LinkTags.Companion.LINK_TAGS
import com.techtaurant.mainserver.jooq.tables.Links.Companion.LINKS
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.jooq.tables.UserLinks.Companion.USER_LINKS
import com.techtaurant.mainserver.jooq.tables.records.LinksRecord
import com.techtaurant.mainserver.jooq.tables.records.TagsRecord
import com.techtaurant.mainserver.link.dto.LinkCursor
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.enums.LinkPeriod
import com.techtaurant.mainserver.link.enums.LinkPreviewStatus
import com.techtaurant.mainserver.link.enums.LinkSortType
import com.techtaurant.mainserver.link.infrastructure.out.LinkPreviewAttempt.Companion.MAX_ATTEMPTS
import com.techtaurant.mainserver.post.entity.Tag
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.InsertSetMoreStep
import org.jooq.impl.DSL
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Optional
import java.util.UUID

/** 공개 링크의 키셋 페이지를 jOOQ DSL로 조회한다. */
@Repository
class LinkJooqRepository(
    private val dsl: DSLContext,
) : LinkRepository {
    override fun save(link: Link): Link {
        val id = link.id ?: UuidCreator.getTimeOrderedEpoch().also { link.id = it }
        val now = Instant.now()
        if (dsl.fetchExists(LINKS, LINKS.ID.eq(id))) {
            // 조회수/좋아요는 increment/decrement SQL이 원자적으로 소유하므로,
            // 크롤 갱신이 조회 시점 값을 그대로 덮어써 동시 증감을 유실시키지 않도록 UPDATE 대상에서 제외한다.
            dsl.update(LINKS).set(LINKS.TITLE, link.title).set(LINKS.URL, link.url).set(LINKS.SUMMARY, link.summary)
                .set(LINKS.CREATED_AT_UTC, link.createdAt.atOffset(ZoneOffset.UTC))
                .set(LINKS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC)).where(LINKS.ID.eq(id)).execute()
            syncLinkTags(id, link.tags.map { requireNotNull(it.id) }.toSet())
        } else {
            insertLink(link, id, now).execute()
            insertLinkTags(id, link.tags.map { requireNotNull(it.id) })
        }
        link.updatedAt = now
        return link
    }

    /**
     * 저장하려는 태그 집합과 현재 link_tags 행을 비교해 실제 변경분만 반영한다.
     * 크롤 갱신은 태그를 바꾸지 않으므로, 전체 삭제/재삽입을 두면 실행마다 기존 링크의 태그 행이
     * 그대로 재작성되고 같은 링크를 동시에 갱신하는 배치끼리 잠금 경합이 생긴다.
     */
    private fun syncLinkTags(
        linkId: UUID,
        tagIds: Set<UUID>,
    ) {
        val currentTagIds =
            dsl.select(LINK_TAGS.TAG_ID)
                .from(LINK_TAGS)
                .where(LINK_TAGS.LINK_ID.eq(linkId))
                .fetch(LINK_TAGS.TAG_ID)
                .filterNotNull()
                .toSet()
        val removedTagIds = currentTagIds - tagIds
        val addedTagIds = tagIds - currentTagIds

        if (removedTagIds.isNotEmpty()) {
            dsl.deleteFrom(LINK_TAGS).where(LINK_TAGS.LINK_ID.eq(linkId).and(LINK_TAGS.TAG_ID.`in`(removedTagIds))).execute()
        }
        insertLinkTags(linkId, addedTagIds)
    }

    override fun insertLinkTags(
        linkId: UUID,
        tagIds: Collection<UUID>,
    ) {
        if (tagIds.isEmpty()) return
        dsl.insertInto(LINK_TAGS, LINK_TAGS.LINK_ID, LINK_TAGS.TAG_ID)
            .valuesOfRows(tagIds.map { DSL.row(linkId, it) })
            .execute()
    }

    override fun countRegistrationsSince(
        registrantUserId: UUID,
        since: Instant,
    ): Int =
        dsl.fetchCount(
            LINKS,
            LINKS.REGISTRANT_USER_ID.eq(registrantUserId).and(LINKS.CREATED_AT_UTC.ge(since.atOffset(ZoneOffset.UTC))),
        )

    override fun saveAndFlush(link: Link): Link = save(link)

    override fun insertIfAbsent(link: Link): Boolean {
        val id = link.id ?: UuidCreator.getTimeOrderedEpoch()
        val now = Instant.now()
        val insertedCount = insertLink(link, id, now).onConflictDoNothing().execute()
        if (insertedCount == 0) {
            return false
        }

        link.id = id
        link.updatedAt = now
        insertLinkTags(id, link.tags.map { requireNotNull(it.id) })
        return true
    }

    private fun insertLink(
        link: Link,
        id: UUID,
        now: Instant,
    ): InsertSetMoreStep<LinksRecord> =
        dsl.insertInto(LINKS)
            .set(LINKS.ID, id)
            .set(LINKS.TITLE, link.title)
            .set(LINKS.URL, link.url)
            .set(LINKS.CANONICAL_URL, link.canonicalUrl)
            .set(LINKS.REGISTRANT_USER_ID, link.registrantUserId)
            .set(LINKS.PREVIEW_STATUS, link.previewStatus)
            .set(LINKS.SUMMARY, link.summary)
            .set(LINKS.VIEW_COUNT, link.viewCount)
            .set(LINKS.LIKE_COUNT, link.likeCount)
            .set(LINKS.CREATED_AT_UTC, link.createdAt.atOffset(ZoneOffset.UTC))
            .set(LINKS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))

    override fun fillCanonicalUrlIfAbsent(
        linkId: UUID,
        canonicalUrl: String,
    ): Boolean =
        try {
            // PostgreSQL은 오류가 난 트랜잭션의 다음 문장을 모두 거절하므로 이 문장만 savepoint로 되돌린다.
            val filledCount =
                dsl.transactionResult { configuration ->
                    configuration.dsl()
                        .update(LINKS)
                        .set(LINKS.CANONICAL_URL, canonicalUrl)
                        .where(LINKS.ID.eq(linkId).and(LINKS.CANONICAL_URL.isNull))
                        .execute()
                }
            filledCount > 0
        } catch (exception: DuplicateKeyException) {
            false
        }

    private val pending = LINKS.PREVIEW_STATUS.eq(DSL.inline(LinkPreviewStatus.PENDING, LINKS.PREVIEW_STATUS.dataType))
    private val databaseNow = DSL.field("now()", LINKS.PREVIEW_ATTEMPTED_AT_UTC.dataType)

    private fun previewDue(): Condition {
        val attemptedAt = LINKS.PREVIEW_ATTEMPTED_AT_UTC
        return pending.and(attemptedAt.isNull.or(attemptedAt.lt(DSL.field("now() - interval '1 minute'", attemptedAt.dataType))))
    }

    override fun claimPreview(linkId: UUID): LinkPreviewAttempt? =
        dsl.update(LINKS)
            .set(LINKS.PREVIEW_ATTEMPT_COUNT, LINKS.PREVIEW_ATTEMPT_COUNT.plus(1))
            .set(LINKS.PREVIEW_ATTEMPTED_AT_UTC, databaseNow)
            .where(LINKS.ID.eq(linkId))
            .and(previewDue())
            .and(LINKS.PREVIEW_ATTEMPT_COUNT.lt(MAX_ATTEMPTS))
            .returning(LINKS.URL, LINKS.PREVIEW_ATTEMPT_COUNT)
            .fetchOne { LinkPreviewAttempt(linkId, requireNotNull(it.url), requireNotNull(it.previewAttemptCount)) }

    private fun currentAttempt(attempt: LinkPreviewAttempt): Condition =
        pending.and(LINKS.ID.eq(attempt.linkId)).and(LINKS.PREVIEW_ATTEMPT_COUNT.eq(attempt.count))

    override fun completePreview(
        attempt: LinkPreviewAttempt,
        title: String?,
        summary: String,
    ) {
        dsl.update(LINKS)
            .set(LINKS.SUMMARY, summary)
            .apply { if (title != null) set(LINKS.TITLE, title) }
            .set(LINKS.PREVIEW_STATUS, LinkPreviewStatus.COMPLETED)
            .set(LINKS.UPDATED_AT_UTC, databaseNow)
            .where(currentAttempt(attempt))
            .execute()
    }

    override fun failPreview(attempt: LinkPreviewAttempt) = failPreviews(currentAttempt(attempt))

    private fun failPreviews(condition: Condition) {
        dsl.update(LINKS)
            .set(LINKS.PREVIEW_STATUS, LinkPreviewStatus.FAILED)
            .set(LINKS.UPDATED_AT_UTC, databaseNow)
            .where(condition)
            .execute()
    }

    override fun preparePreviewRetries(limit: Int): List<UUID> {
        val (exhausted, retryable) =
            dsl.select(LINKS.ID, LINKS.PREVIEW_ATTEMPT_COUNT)
                .from(LINKS)
                .where(previewDue())
                .orderBy(LINKS.CREATED_AT_UTC)
                .limit(limit)
                .fetch()
                .partition { requireNotNull(it.value2()) >= MAX_ATTEMPTS }
        if (exhausted.isNotEmpty()) {
            failPreviews(previewDue().and(LINKS.ID.`in`(exhausted.map { it.value1() })))
        }
        return retryable.map { requireNotNull(it.value1()) }
    }

    override fun findIdsReferencedByMessages(linkIds: Collection<UUID>): Set<UUID> {
        if (linkIds.isEmpty()) return emptySet()

        dsl.select(LINKS.ID).from(LINKS)
            .where(LINKS.ID.`in`(linkIds))
            .orderBy(LINKS.ID)
            .forUpdate()
            .execute()

        return dsl.selectDistinct(MESSAGES.LINK_ID).from(MESSAGES)
            .where(MESSAGES.LINK_ID.`in`(linkIds))
            .fetchSet { requireNotNull(it.value1()) }
    }

    override fun delete(link: Link) {
        link.id?.let { id ->
            dsl.deleteFrom(LINK_TAGS).where(LINK_TAGS.LINK_ID.eq(id)).execute()
            dsl.deleteFrom(LINKS).where(LINKS.ID.eq(id)).execute()
        }
    }

    override fun deleteAll() {
        dsl.deleteFrom(LINKS).execute()
    }

    override fun deleteAllInBatch() {
        dsl.deleteFrom(LINKS).execute()
    }

    override fun findAll(): List<Link> = fetchLinks(DSL.trueCondition())

    override fun incrementViewCount(linkId: UUID) {
        dsl.update(LINKS).set(LINKS.VIEW_COUNT, LINKS.VIEW_COUNT.plus(1L)).where(LINKS.ID.eq(linkId)).execute()
    }

    override fun incrementLikeCount(linkId: UUID) {
        dsl.update(LINKS).set(LINKS.LIKE_COUNT, LINKS.LIKE_COUNT.plus(1L)).where(LINKS.ID.eq(linkId)).execute()
    }

    override fun decrementLikeCount(linkId: UUID) {
        dsl.update(LINKS).set(LINKS.LIKE_COUNT, LINKS.LIKE_COUNT.minus(1L)).where(LINKS.ID.eq(linkId)).execute()
    }

    override fun findById(id: UUID): Optional<Link> = Optional.ofNullable(findByIdWithTags(id))

    override fun existsById(id: UUID): Boolean = dsl.fetchExists(LINKS, LINKS.ID.eq(id))

    override fun findByUrl(url: String): Link? = fetchLinks(LINKS.URL.eq(url)).firstOrNull()

    override fun findByCanonicalUrl(canonicalUrl: String): Link? = fetchLinks(LINKS.CANONICAL_URL.eq(canonicalUrl)).firstOrNull()

    override fun findByIdWithTags(linkId: UUID): Link? = fetchLinks(LINKS.ID.eq(linkId)).firstOrNull()

    override fun findAllWithTags(): List<Link> = fetchLinks(DSL.trueCondition())

    override fun findAllByConnectedUserIdWithTags(companyUserId: UUID): List<Link> =
        fetchLinks(
            DSL.exists(
                dsl.selectOne().from(USER_LINKS).where(USER_LINKS.LINK_ID.eq(LINKS.ID).and(USER_LINKS.USER_ID.eq(companyUserId))),
            ),
        )

    override fun findLinkSummariesByIds(linkIds: List<UUID>): List<LinkSummary> {
        if (linkIds.isEmpty()) return emptyList()

        return dsl.select(LINKS.ID, LINKS.TITLE, LINKS.SUMMARY, LINKS.URL, LINKS.CANONICAL_URL)
            .from(LINKS)
            .where(LINKS.ID.`in`(linkIds))
            .fetch { row ->
                LinkSummary(
                    id = requireNotNull(row[LINKS.ID]),
                    title = requireNotNull(row[LINKS.TITLE]),
                    summary = requireNotNull(row[LINKS.SUMMARY]),
                    url = requireNotNull(row[LINKS.URL]),
                    canonicalUrl = row[LINKS.CANONICAL_URL],
                )
            }
    }

    override fun findAllByIdInWithTags(linkIds: List<UUID>): List<Link> =
        if (linkIds.isEmpty()) emptyList() else fetchLinks(LINKS.ID.`in`(linkIds))

    override fun findPublicLinkIds(
        cursor: LinkCursor?,
        limit: Int,
        sortType: LinkSortType,
        period: LinkPeriod,
        sourceCompanyUserId: UUID?,
        tag: String?,
    ): List<RankedLinkId> =
        run {
            when (sortType) {
                LinkSortType.PUBLISHED -> findPublishedLinks(cursor, limit, period, sourceCompanyUserId, tag)
                LinkSortType.LIKE, LinkSortType.SAVE -> findStatRankedLinks(cursor, limit, sortType, period, sourceCompanyUserId, tag)
            }
        }

    override fun countPublicLinksByTag(tag: String): Long =
        dsl.fetchCount(LINKS, baseCondition(sourceCompanyUserId = null, tag = tag)).toLong()

    private fun findPublishedLinks(
        cursor: LinkCursor?,
        limit: Int,
        period: LinkPeriod,
        sourceCompanyUserId: UUID?,
        tag: String?,
    ): List<RankedLinkId> {
        val conditions = mutableListOf(baseCondition(sourceCompanyUserId, tag))
        period.days?.let {
                days ->
            conditions += LINKS.CREATED_AT_UTC.ge(Instant.now().minus(days.toLong(), ChronoUnit.DAYS).atOffset(ZoneOffset.UTC))
        }
        cursor?.let { conditions += createdAtCursorCondition(it) }

        return dsl.select(LINKS.ID)
            .from(LINKS)
            .where(conditions)
            .orderBy(LINKS.CREATED_AT_UTC.desc(), LINKS.ID.desc())
            .limit(limit)
            .fetch { record -> RankedLinkId(linkId = requireNotNull(record[LINKS.ID]), sortValue = 0L) }
    }

    private fun findStatRankedLinks(
        cursor: LinkCursor?,
        limit: Int,
        sortType: LinkSortType,
        period: LinkPeriod,
        sourceCompanyUserId: UUID?,
        tag: String?,
    ): List<RankedLinkId> {
        val sortValue = dailyStatSum(sortType)
        val conditions = mutableListOf(baseCondition(sourceCompanyUserId, tag))
        period.days?.let { days -> conditions += LINK_DAILY_STATS.STAT_DATE.ge(statsCutoffDate(days)) }
        val cursorCondition = cursor?.let { statsCursorCondition(it, sortValue) }

        return dsl.select(LINKS.ID, sortValue)
            .from(LINKS)
            .join(LINK_DAILY_STATS).on(LINK_DAILY_STATS.LINK_ID.eq(LINKS.ID))
            .where(conditions)
            .groupBy(LINKS.ID, LINKS.CREATED_AT_UTC)
            .having(cursorCondition ?: DSL.trueCondition())
            .orderBy(sortValue.desc(), LINKS.CREATED_AT_UTC.desc(), LINKS.ID.desc())
            .limit(limit)
            .fetch { record ->
                RankedLinkId(
                    linkId = requireNotNull(record[LINKS.ID]),
                    sortValue = requireNotNull(record[sortValue]),
                )
            }
    }

    private fun baseCondition(
        sourceCompanyUserId: UUID?,
        tag: String?,
    ): Condition {
        val conditions = mutableListOf<Condition>()
        sourceCompanyUserId?.let { userId ->
            conditions +=
                DSL.exists(
                    dsl.selectOne()
                        .from(USER_LINKS)
                        .where(USER_LINKS.LINK_ID.eq(LINKS.ID).and(USER_LINKS.USER_ID.eq(userId))),
                )
        }
        tag?.let { tagName ->
            conditions +=
                DSL.exists(
                    dsl.selectOne()
                        .from(LINK_TAGS)
                        .join(TAGS).on(LINK_TAGS.TAG_ID.eq(TAGS.ID))
                        .where(LINK_TAGS.LINK_ID.eq(LINKS.ID).and(TAGS.NAME.eq(tagName))),
                )
        }

        return conditions.fold(DSL.trueCondition(), Condition::and)
    }

    private fun createdAtCursorCondition(cursor: LinkCursor): Condition {
        val cursorInstant = cursor.sortInstant.atOffset(ZoneOffset.UTC)
        return LINKS.CREATED_AT_UTC.lt(cursorInstant)
            .or(LINKS.CREATED_AT_UTC.eq(cursorInstant).and(LINKS.ID.lt(cursor.id)))
    }

    private fun statsCursorCondition(
        cursor: LinkCursor,
        sortValue: Field<Long>,
    ): Condition {
        val cursorInstant = cursor.sortInstant.atOffset(ZoneOffset.UTC)
        val sameSortValue = sortValue.eq(cursor.sortValue)

        return sortValue.lt(cursor.sortValue)
            .or(sameSortValue.and(LINKS.CREATED_AT_UTC.lt(cursorInstant)))
            .or(sameSortValue.and(LINKS.CREATED_AT_UTC.eq(cursorInstant)).and(LINKS.ID.lt(cursor.id)))
    }

    private fun dailyStatSum(sortType: LinkSortType): Field<Long> {
        val countField =
            when (sortType) {
                LinkSortType.LIKE -> LINK_DAILY_STATS.LIKE_COUNT
                LinkSortType.SAVE -> LINK_DAILY_STATS.SAVE_COUNT
                LinkSortType.PUBLISHED -> error("PUBLISHED 정렬에는 일별 집계가 없습니다")
            }

        return DSL.coalesce(DSL.sum(countField).cast(Long::class.java), 0L)
    }

    private fun statsCutoffDate(days: Int): LocalDate = LocalDate.now(ZoneOffset.UTC).minusDays(days.toLong())

    private fun fetchLinks(condition: Condition): List<Link> {
        val rows =
            dsl.select(*LINKS.fields(), *TAGS.fields())
                .from(LINKS)
                .leftJoin(LINK_TAGS).on(LINK_TAGS.LINK_ID.eq(LINKS.ID))
                .leftJoin(TAGS).on(LINK_TAGS.TAG_ID.eq(TAGS.ID))
                .where(condition)
                .fetch()

        return rows.groupBy { requireNotNull(it[LINKS.ID]) }.map { (_, linkRows) -> toLink(linkRows) }
    }

    private fun toLink(rows: List<org.jooq.Record>): Link {
        val linkRecord = rows.first().into(LINKS)
        val tags = rows.mapNotNull { row -> row.into(TAGS).takeIf { it.id != null }?.toTag() }.toMutableSet()

        return linkRecord.toLink(tags)
    }

    private fun LinksRecord.toLink(tags: MutableSet<Tag>): Link =
        Link(
            title = requireNotNull(title),
            url = requireNotNull(url),
            summary = requireNotNull(summary),
            tags = tags,
            viewCount = requireNotNull(viewCount),
            likeCount = requireNotNull(likeCount),
            createdAt = requireNotNull(createdAtUtc).toInstant(),
            canonicalUrl = canonicalUrl,
            registrantUserId = registrantUserId,
            previewStatus = requireNotNull(previewStatus),
        ).apply {
            id = requireNotNull(this@toLink.id)
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private fun TagsRecord.toTag(): Tag =
        Tag(requireNotNull(name)).apply {
            id = requireNotNull(this@toTag.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }
}
