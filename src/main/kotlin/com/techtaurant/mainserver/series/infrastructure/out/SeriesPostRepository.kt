package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.series.dto.SeriesCandidatePostResponse
import com.techtaurant.mainserver.series.entity.Series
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

    // 여러 글이 각각 몇 개의 시리즈에 담겼는지 한 번에 세어 글 ID별로 돌려준다. 시리즈에 담기지 않은 글은 빠진다.
    fun countSeriesByPostIds(postIds: Collection<UUID>): Map<UUID, Int>

    // 시리즈에 담긴 글 ID를 순서대로 돌려준다.
    fun findPostIdsBySeriesId(seriesId: UUID): List<UUID>

    // 시리즈마다 보는 사람에게 보이는 글을 순서대로 돌려준다. 공개 글과 보는 사람 본인의 비공개 글만 보이고, 보는 사람이 차단한 작성자의 글은 빠진다.
    fun findVisiblePostsBySeriesIds(
        seriesIds: Collection<UUID>,
        viewerId: UUID?,
    ): List<VisibleSeriesPostProjection>

    // 시리즈에서 글을 뺀다. 빠진 자리의 순서는 당기지 않으며, 지운 연결 수를 돌려준다.
    fun deletePost(
        seriesId: UUID,
        postId: UUID,
    ): Int

    // 조직 시리즈면 그 조직 글을, 개인 시리즈면 주인이 쓰거나 공동 저자로 참여한 개인 글을 발행 글 중에서 최신순으로 찾는다.
    fun findCandidatePosts(
        series: Series,
        titleKeyword: String?,
    ): List<SeriesCandidatePostResponse>
}
