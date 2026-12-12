package com.techtaurant.mainserver.series.infrastructure.out

import java.util.UUID

interface SeriesPostRepository {
    // 같은 시리즈에 동시에 글을 더하면 순서가 겹쳐 유니크 위반이 나므로, 호출하는 쪽이 시리즈 단위로 잠근 뒤 부른다.
    fun appendPost(
        seriesId: UUID,
        postId: UUID,
    ): Int

    // 시리즈에 담긴 글 전부를 새 순서대로 받아야 한다. 일부만 넘기면 빠진 글의 순서와 겹쳐 유니크 위반이 날 수 있다.
    fun updatePositions(
        seriesId: UUID,
        orderedPostIds: List<UUID>,
    ): Int

    fun findSeriesIdsByPostId(postId: UUID): List<UUID>
}
