package com.techtaurant.mainserver.link.infrastructure.out

import com.techtaurant.mainserver.link.dto.LinkCursor
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.enums.LinkPeriod
import com.techtaurant.mainserver.link.enums.LinkSortType
import java.time.Instant
import java.util.Optional
import java.util.UUID

interface LinkRepository {
    fun save(link: Link): Link

    fun saveAndFlush(link: Link): Link

    fun insertIfAbsent(link: Link): Boolean

    fun insertLinkTags(
        linkId: UUID,
        tagIds: Collection<UUID>,
    )

    fun countRegistrationsSince(
        registrantUserId: UUID,
        since: Instant,
    ): Int

    fun fillCanonicalUrlIfAbsent(
        linkId: UUID,
        canonicalUrl: String,
    ): Boolean

    fun claimPreview(linkId: UUID): LinkPreviewAttempt?

    fun completePreview(
        attempt: LinkPreviewAttempt,
        title: String?,
        summary: String,
    )

    fun failPreview(attempt: LinkPreviewAttempt)

    fun preparePreviewRetries(limit: Int): List<UUID>

    // 삭제 후보 링크를 ID 순으로 FOR UPDATE 잠근 뒤 별도 쿼리로 삭제된 메시지까지 참조를 확인한다.
    fun findIdsReferencedByMessages(linkIds: Collection<UUID>): Set<UUID>

    fun delete(link: Link)

    fun deleteAll()

    fun deleteAllInBatch()

    fun findAll(): List<Link>

    fun incrementViewCount(linkId: UUID)

    fun incrementLikeCount(linkId: UUID)

    fun decrementLikeCount(linkId: UUID)

    fun findById(id: UUID): Optional<Link>

    fun existsById(id: UUID): Boolean

    /**
     * 정렬 타입과 기간 필터를 적용해 공개 링크 ID를 정렬 순서대로 조회합니다.
     *
     * 엔티티 fetch는 호출 측에서 [LinkRepository.findAllByIdInWithTags]로 수행하며,
     * 이 메서드는 정렬값을 포함한 ID 목록만 반환합니다.
     *
     * @param cursor 커서 (null이면 첫 페이지)
     * @param limit 조회 개수 (hasNext 판별을 위해 보통 size + 1을 전달)
     * @param sortType 정렬 타입
     * @param period 기간 필터 (PUBLISHED는 생성일, LIKE/SAVE는 일별 집계 윈도우)
     * @param sourceCompanyUserId 출처 회사 사용자 ID 필터 (null이면 전체)
     * @param tag 태그명 필터 (null이면 전체)
     * @return 정렬 순서를 유지한 ID + 정렬값 목록
     */
    fun findPublicLinkIds(
        cursor: LinkCursor?,
        limit: Int,
        sortType: LinkSortType,
        period: LinkPeriod,
        sourceCompanyUserId: UUID?,
        tag: String?,
    ): List<RankedLinkId>

    fun countPublicLinksByTag(tag: String): Long

    fun findByUrl(url: String): Link?

    fun findByCanonicalUrl(canonicalUrl: String): Link?

    fun findByIdWithTags(linkId: UUID): Link?

    fun findAllWithTags(): List<Link>

    fun findAllByConnectedUserIdWithTags(companyUserId: UUID): List<Link>

    fun findLinkSummariesByIds(linkIds: List<UUID>): List<LinkSummary>

    fun findAllByIdInWithTags(linkIds: List<UUID>): List<Link>
}

class LinkPreviewAttempt(
    val linkId: UUID,
    val url: String,
    val count: Int,
) {
    companion object {
        const val MAX_ATTEMPTS = 3
    }
}

data class LinkSummary(
    val id: UUID,
    val title: String,
    val summary: String,
    val url: String,
    val canonicalUrl: String?,
)

/**
 * 정렬 순서대로 조회된 링크 ID와 실제 정렬값
 *
 * @property linkId 링크 ID
 * @property sortValue LIKE/SAVE 정렬 시 기간 집계 합 (PUBLISHED는 0)
 */
data class RankedLinkId(
    val linkId: UUID,
    val sortValue: Long,
)
