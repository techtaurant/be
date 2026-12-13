package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.common.lexorank.LexoRank
import com.techtaurant.mainserver.jooq.tables.SeriesPosts.Companion.SERIES_POSTS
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
}
