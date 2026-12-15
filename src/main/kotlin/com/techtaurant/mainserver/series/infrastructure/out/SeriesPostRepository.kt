package com.techtaurant.mainserver.series.infrastructure.out

import java.util.UUID

interface SeriesPostRepository {
    // 같은 시리즈에 동시에 글을 더하면 같은 rank로 담겨 순서가 겹치므로, 호출하는 쪽이 시리즈 단위로 잠근 뒤 부른다.
    fun appendPost(
        seriesId: UUID,
        postId: UUID,
    ): String

    // 순서를 바꾼 글의 rank만 받아 고친다. 다른 글의 rank와 겹쳐도 되며, 겹치면 글 ID 순으로 정렬된다.
    fun updateRanks(
        seriesId: UUID,
        rankByPostId: Map<UUID, String>,
    ): Int

    fun findSeriesIdsByPostId(postId: UUID): List<UUID>
}
