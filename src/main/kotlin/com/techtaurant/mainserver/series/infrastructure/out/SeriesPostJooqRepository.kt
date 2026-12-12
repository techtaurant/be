package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.SeriesPosts.Companion.SERIES_POSTS
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
class SeriesPostJooqRepository(
    private val dsl: DSLContext,
) : SeriesPostRepository {
    // 시리즈에서 가장 뒤에 있는 글 다음 순서로 담고, 비어 있는 시리즈면 0번째로 담는다. 담긴 순서를 돌려준다.
    override fun appendPost(
        seriesId: UUID,
        postId: UUID,
    ): Int {
        val nextPosition =
            DSL.select(DSL.coalesce(DSL.max(SERIES_POSTS.POSITION).plus(1), 0))
                .from(SERIES_POSTS)
                .where(SERIES_POSTS.SERIES_ID.eq(seriesId))
        val appendedPosition =
            dsl.insertInto(SERIES_POSTS)
                .set(SERIES_POSTS.SERIES_ID, seriesId)
                .set(SERIES_POSTS.POST_ID, postId)
                .set(SERIES_POSTS.POSITION, nextPosition)
                .returning(SERIES_POSTS.POSITION)
                .fetchOne(SERIES_POSTS.POSITION)
        return requireNotNull(appendedPosition)
    }

    // 받은 목록의 앞에서부터 0, 1, 2… 순서를 한 UPDATE 문으로 매긴다.
    // 순서 유니크 제약이 DEFERRABLE이라 글끼리 순서를 맞바꾸는 도중의 중복은 문장이 끝난 뒤에만 검사된다.
    override fun updatePositions(
        seriesId: UUID,
        orderedPostIds: List<UUID>,
    ): Int {
        if (orderedPostIds.isEmpty()) {
            return 0
        }
        val positionByPostId: Map<UUID?, Int> = orderedPostIds.withIndex().associate { (position, postId) -> postId to position }
        val newPosition = DSL.case_(SERIES_POSTS.POST_ID).mapValues(positionByPostId)
        return dsl.update(SERIES_POSTS)
            .set(SERIES_POSTS.POSITION, newPosition)
            .where(SERIES_POSTS.SERIES_ID.eq(seriesId))
            .and(SERIES_POSTS.POST_ID.`in`(orderedPostIds))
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
