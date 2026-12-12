package com.techtaurant.mainserver.series.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.Series.Companion.SERIES
import com.techtaurant.mainserver.jooq.tables.SeriesPosts.Companion.SERIES_POSTS
import com.techtaurant.mainserver.jooq.tables.records.SeriesRecord
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class SeriesJooqRepository(
    private val dsl: DSLContext,
) : SeriesRepository {
    // 주인과 만든 사람은 바뀌지 않으므로, 이미 저장된 시리즈를 다시 저장하면 이름·소개와 수정 시각만 갱신한다.
    override fun save(series: Series): Series {
        val id = series.id ?: UuidCreator.getTimeOrderedEpoch().also { series.id = it }
        val now = Instant.now()
        val createdAtUtc =
            dsl.insertInto(SERIES)
                .set(SERIES.ID, id)
                .set(SERIES.OWNER_USER_ID, series.ownerUser?.let { requireNotNull(it.id) })
                .set(SERIES.OWNER_ORGANIZATION_ID, series.ownerOrganization?.let { requireNotNull(it.id) })
                .set(SERIES.CREATOR_USER_ID, requireNotNull(series.creator.id))
                .set(SERIES.TITLE, series.title)
                .set(SERIES.DESCRIPTION, series.description)
                .set(SERIES.CREATED_AT_UTC, series.createdAt.atOffset(ZoneOffset.UTC))
                .set(SERIES.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .onConflict(SERIES.ID)
                .doUpdate()
                .set(SERIES.TITLE, series.title)
                .set(SERIES.DESCRIPTION, series.description)
                .set(SERIES.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .returning(SERIES.CREATED_AT_UTC)
                .fetchOne(SERIES.CREATED_AT_UTC)
        series.createdAt = requireNotNull(createdAtUtc).toInstant()
        series.updatedAt = now
        return series
    }

    override fun findById(seriesId: UUID): Series? =
        dsl.selectFrom(SERIES)
            .where(SERIES.ID.eq(seriesId))
            .fetchOne()
            ?.toSeries()

    override fun findByIdForUpdate(seriesId: UUID): Series? =
        dsl.selectFrom(SERIES)
            .where(SERIES.ID.eq(seriesId))
            .forNoKeyUpdate()
            .fetchOne()
            ?.toSeries()

    override fun findAllByOwnerUserId(ownerUserId: UUID): List<Series> =
        dsl.selectFrom(SERIES)
            .where(SERIES.OWNER_USER_ID.eq(ownerUserId))
            .fetch()
            .map { it.toSeries() }

    override fun findAllByOwnerOrganizationId(ownerOrganizationId: UUID): List<Series> =
        dsl.selectFrom(SERIES)
            .where(SERIES.OWNER_ORGANIZATION_ID.eq(ownerOrganizationId))
            .fetch()
            .map { it.toSeries() }

    override fun findAllByPostId(postId: UUID): List<Series> =
        dsl.select(SERIES.asterisk())
            .from(SERIES)
            .join(SERIES_POSTS).on(SERIES_POSTS.SERIES_ID.eq(SERIES.ID))
            .where(SERIES_POSTS.POST_ID.eq(postId))
            .orderBy(SERIES.CREATED_AT_UTC, SERIES.ID)
            .fetchInto(SERIES)
            .map { it.toSeries() }

    // 담긴 글 연결(series_posts)은 FK ON DELETE CASCADE로 함께 지워지고 글은 남는다.
    override fun deleteById(seriesId: UUID) {
        dsl.deleteFrom(SERIES)
            .where(SERIES.ID.eq(seriesId))
            .execute()
    }

    private fun SeriesRecord.toSeries(): Series =
        Series(
            ownerUser = ownerUserId?.let { userReference(it) },
            ownerOrganization = ownerOrganizationId?.let { organizationReference(it) },
            creator = userReference(requireNotNull(creatorUserId)),
            title = requireNotNull(title),
            description = description,
        ).apply {
            id = requireNotNull(this@toSeries.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private fun organizationReference(organizationId: UUID): Organization =
        Organization(name = "", description = null, logoAttachmentId = null).apply { id = organizationId }

    private fun userReference(userId: UUID): User = User("", "", OAuthProvider.GOOGLE, "", UserRole.USER, "").apply { id = userId }
}
