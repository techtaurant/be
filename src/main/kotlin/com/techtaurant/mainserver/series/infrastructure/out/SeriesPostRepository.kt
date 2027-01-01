package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.series.dto.SeriesCandidatePostResponse
import com.techtaurant.mainserver.series.entity.Series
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

    // 여러 글이 각각 몇 개의 시리즈에 담겼는지 한 번에 세어 글 ID별로 돌려준다. 시리즈에 담기지 않은 글은 빠진다.
    fun countSeriesByPostIds(postIds: Collection<UUID>): Map<UUID, Int>

    // 시리즈에 담긴 글 ID를 순서대로 돌려준다.
    fun findPostIdsBySeriesId(seriesId: UUID): List<UUID>

    // 시리즈마다 보는 사람에게 보이는 글을 순서대로 돌려준다. 공개 글과 보는 사람 본인의 비공개 글만 보이고, 보는 사람이 차단한 작성자의 글은 빠진다.
    fun findVisiblePostsBySeriesIds(
        seriesIds: Collection<UUID>,
        viewerId: UUID?,
    ): List<VisibleSeriesPostProjection>

    // findVisiblePostsBySeriesIds와 같은 글을 같은 순서로 돌려주되, 제목과 본문 글자 수를 함께 읽는다. 본문은 옮겨 오지 않고 DB에서 글자 수만 센다.
    fun findVisibleNavigationPostsBySeriesIds(
        seriesIds: Collection<UUID>,
        viewerId: UUID?,
    ): List<VisibleSeriesNavigationPostProjection>

    // 시리즈에서 글을 뺀다. 빠진 자리의 순서는 당기지 않으며, 지운 연결 수를 돌려준다.
    fun deletePost(
        seriesId: UUID,
        postId: UUID,
    ): Int

    fun deleteByPostId(postId: UUID): Int

    // 조직 시리즈면 그 조직 글을, 개인 시리즈면 주인이 쓰거나 공동 저자로 참여한 개인 글을 발행 글 중에서 최신순으로 찾는다.
    fun findCandidatePosts(
        series: Series,
        titleKeyword: String?,
    ): List<SeriesCandidatePostResponse>
}
