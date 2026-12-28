package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.common.lexorank.LexoRank
import com.techtaurant.mainserver.jooq.tables.PostCoauthors.Companion.POST_COAUTHORS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.SeriesPosts.Companion.SERIES_POSTS
import com.techtaurant.mainserver.jooq.tables.Users.Companion.USERS
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.visibleToViewerCondition
import com.techtaurant.mainserver.series.dto.SeriesCandidatePostResponse
import com.techtaurant.mainserver.series.entity.Series
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class SeriesPostJooqRepository(
    private val dsl: DSLContext,
) : SeriesPostRepository {
    // 시리즈에서 가장 뒤에 있는 글의 다음 rank로 담고, 비어 있는 시리즈면 가운데 rank로 담는다. 담긴 rank를 돌려준다.
    override fun appendPost(
        seriesId: UUID,
        postId: UUID,
    ): String {
        val lastRank =
            dsl.select(DSL.max(SERIES_POSTS.RANK))
                .from(SERIES_POSTS)
                .where(SERIES_POSTS.SERIES_ID.eq(seriesId))
                .fetchOne(0, String::class.java)
        val appendedRank = lastRank?.let { LexoRank.next(it) } ?: LexoRank.INITIAL
        dsl.insertInto(SERIES_POSTS)
            .set(SERIES_POSTS.SERIES_ID, seriesId)
            .set(SERIES_POSTS.POST_ID, postId)
            .set(SERIES_POSTS.RANK, appendedRank)
            .execute()
        return appendedRank
    }

    // 받은 글들의 rank만 한 UPDATE 문으로 바꾼다. 시리즈에 없는 글은 무시되며, 바뀐 연결 수를 돌려준다.
    override fun updateRanks(
        seriesId: UUID,
        rankByPostId: Map<UUID, String>,
    ): Int {
        if (rankByPostId.isEmpty()) {
            return 0
        }
        val newRank = DSL.case_(SERIES_POSTS.POST_ID).mapValues(rankByPostId.mapKeys<UUID, String, UUID?> { it.key })
        return dsl.update(SERIES_POSTS)
            .set(SERIES_POSTS.RANK, newRank)
            .where(SERIES_POSTS.SERIES_ID.eq(seriesId))
            .and(SERIES_POSTS.POST_ID.`in`(rankByPostId.keys))
            .execute()
    }

    override fun findSeriesIdsByPostId(postId: UUID): List<UUID> =
        dsl.select(SERIES_POSTS.SERIES_ID)
            .from(SERIES_POSTS)
            .where(SERIES_POSTS.POST_ID.eq(postId))
            .orderBy(SERIES_POSTS.SERIES_ID)
            .fetch(SERIES_POSTS.SERIES_ID)
            .filterNotNull()

    override fun countSeriesByPostIds(postIds: Collection<UUID>): Map<UUID, Int> {
        if (postIds.isEmpty()) {
            return emptyMap()
        }
        return dsl.select(SERIES_POSTS.POST_ID, DSL.count())
            .from(SERIES_POSTS)
            .where(SERIES_POSTS.POST_ID.`in`(postIds))
            .groupBy(SERIES_POSTS.POST_ID)
            .fetch()
            .associate { it.value1()!! to it.value2() }
    }

    override fun findPostIdsBySeriesId(seriesId: UUID): List<UUID> =
        dsl.select(SERIES_POSTS.POST_ID)
            .from(SERIES_POSTS)
            .where(SERIES_POSTS.SERIES_ID.eq(seriesId))
            .orderBy(SERIES_POSTS.RANK, SERIES_POSTS.POST_ID)
            .fetch(SERIES_POSTS.POST_ID)
            .filterNotNull()

    override fun findVisiblePostsBySeriesIds(
        seriesIds: Collection<UUID>,
        viewerId: UUID?,
    ): List<VisibleSeriesPostProjection> {
        if (seriesIds.isEmpty()) {
            return emptyList()
        }
        return dsl.select(SERIES_POSTS.SERIES_ID, SERIES_POSTS.POST_ID, SERIES_POSTS.RANK, POSTS.CREATED_AT_UTC)
            .from(SERIES_POSTS)
            .join(POSTS).on(POSTS.ID.eq(SERIES_POSTS.POST_ID))
            .where(SERIES_POSTS.SERIES_ID.`in`(seriesIds))
            .and(visibleToViewerCondition(viewerId))
            .orderBy(SERIES_POSTS.SERIES_ID, SERIES_POSTS.RANK, SERIES_POSTS.POST_ID)
            .fetch { record ->
                VisibleSeriesPostProjection(
                    seriesId = requireNotNull(record.value1()),
                    postId = requireNotNull(record.value2()),
                    rank = requireNotNull(record.value3()),
                    postCreatedAt = requireNotNull(record.value4()).toInstant(),
                )
            }
    }

    override fun findVisibleNavigationPostsBySeriesIds(
        seriesIds: Collection<UUID>,
        viewerId: UUID?,
    ): List<VisibleSeriesNavigationPostProjection> {
        if (seriesIds.isEmpty()) {
            return emptyList()
        }
        return dsl.select(SERIES_POSTS.SERIES_ID, SERIES_POSTS.POST_ID, POSTS.TITLE, POSTS.CREATED_AT_UTC, DSL.charLength(POSTS.CONTENT))
            .from(SERIES_POSTS)
            .join(POSTS).on(POSTS.ID.eq(SERIES_POSTS.POST_ID))
            .where(SERIES_POSTS.SERIES_ID.`in`(seriesIds))
            .and(visibleToViewerCondition(viewerId))
            .orderBy(SERIES_POSTS.SERIES_ID, SERIES_POSTS.RANK, SERIES_POSTS.POST_ID)
            .fetch { record ->
                VisibleSeriesNavigationPostProjection(
                    seriesId = requireNotNull(record.value1()),
                    postId = requireNotNull(record.value2()),
                    title = requireNotNull(record.value3()),
                    postCreatedAt = requireNotNull(record.value4()).toInstant(),
                    characterCount = requireNotNull(record.value5()),
                )
            }
    }

    override fun deletePost(
        seriesId: UUID,
        postId: UUID,
    ): Int =
        dsl.deleteFrom(SERIES_POSTS)
            .where(SERIES_POSTS.SERIES_ID.eq(seriesId))
            .and(SERIES_POSTS.POST_ID.eq(postId))
            .execute()

    override fun findCandidatePosts(
        series: Series,
        titleKeyword: String?,
    ): List<SeriesCandidatePostResponse> {
        val seriesId = requireNotNull(series.id)
        val alreadyInSeries =
            DSL.exists(
                DSL.selectOne().from(SERIES_POSTS).where(SERIES_POSTS.POST_ID.eq(POSTS.ID)).and(SERIES_POSTS.SERIES_ID.eq(seriesId)),
            )
        val otherSeriesCount =
            DSL.field(
                DSL.selectCount().from(SERIES_POSTS).where(SERIES_POSTS.POST_ID.eq(POSTS.ID)).and(SERIES_POSTS.SERIES_ID.ne(seriesId)),
            )
        val publishedCondition = POSTS.STATUS.eq(PostStatusEnum.PUBLISHED)
        val conditions = mutableListOf(publishedCondition, ownerPostCondition(series))
        titleKeyword?.let { conditions += DSL.lower(POSTS.TITLE).like("%${escapeLikeWildcards(it.lowercase())}%", LIKE_ESCAPE_CHAR) }

        return dsl.select(POSTS.ID, POSTS.TITLE, USERS.ID, USERS.NAME, POSTS.CREATED_AT_UTC, alreadyInSeries, otherSeriesCount)
            .from(POSTS)
            .join(USERS).on(POSTS.AUTHOR_ID.eq(USERS.ID))
            .where(conditions)
            .orderBy(POSTS.CREATED_AT_UTC.desc(), POSTS.ID.desc())
            .fetch { record ->
                SeriesCandidatePostResponse(
                    postId = requireNotNull(record.value1()),
                    title = requireNotNull(record.value2()),
                    authorId = requireNotNull(record.value3()),
                    authorName = requireNotNull(record.value4()),
                    createdAt = requireNotNull(record.value5()).toInstant(),
                    alreadyInSeries = requireNotNull(record.value6()),
                    otherSeriesCount = requireNotNull(record.value7()),
                )
            }
    }

    // 조직 시리즈는 그 조직 글만, 개인 시리즈는 주인이 개인으로 쓰거나 공동 저자로 참여한 개인 글만 담을 수 있다.
    private fun ownerPostCondition(series: Series): Condition {
        val organizationId = series.organizationId
        if (organizationId != null) {
            return POSTS.ORGANIZATION_ID.eq(organizationId)
        }
        val creatorId = requireNotNull(series.creator.id)
        val isOwnerCoauthor =
            DSL.exists(
                DSL.selectOne().from(POST_COAUTHORS).where(POST_COAUTHORS.POST_ID.eq(POSTS.ID)).and(POST_COAUTHORS.USER_ID.eq(creatorId)),
            )
        return POSTS.AUTHOR_ID.eq(creatorId).or(isOwnerCoauthor).and(POSTS.ORGANIZATION_ID.isNull)
    }

    // 검색어에 든 LIKE 와일드카드를 글자 그대로 찾도록 이스케이프한다. 역슬래시를 먼저 바꿔야 이중 이스케이프를 피한다.
    private fun escapeLikeWildcards(keyword: String): String =
        keyword.replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

    companion object {
        private const val LIKE_ESCAPE_CHAR = '\\'
    }
}
