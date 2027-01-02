package com.techtaurant.mainserver.link.dto

import com.techtaurant.mainserver.link.application.LinkUrlNormalizer
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.enums.LinkPreviewStatus
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import io.swagger.v3.oas.annotations.media.ArraySchema
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(description = "링크 정적 콘텐츠 상세 응답")
data class LinkContentDetailResponse(
    @field:Schema(description = "링크 ID")
    val id: UUID,
    @field:Schema(description = "제목")
    val title: String,
    @field:Schema(description = "원문 URL")
    val url: String,
    @field:Schema(description = "같은 링크인지 비교할 때 쓰는 정규 주소", example = "https://example.com/article")
    val canonicalUrl: String,
    @field:Schema(description = "짧은 설명")
    val summary: String,
    @field:Schema(description = "제목과 설명 수집 상태. PENDING은 수집 중, COMPLETED는 완료, FAILED는 실패", example = "COMPLETED")
    val previewStatus: LinkPreviewStatus,
    @field:Schema(description = "처음 등록한 사용자. 등록자가 없으면 처음 연결한 회사, 둘 다 없으면 null", nullable = true)
    val registrant: UserSummaryResponse?,
    @field:Schema(description = "링크에 연결된 방 목록. 방 이름순으로 정렬합니다.")
    val rooms: List<LinkRoomResponse>,
    @field:Schema(description = "이 링크에 처음 연결한 회사의 사용자 ID. 연결한 회사가 없으면 null", nullable = true)
    val sourceCompanyUserId: UUID?,
    @field:ArraySchema(schema = Schema(description = "링크 태그명", example = "engineering"))
    val tags: List<String>,
    @field:Schema(description = "링크 생성일")
    val createdAt: Instant,
    @field:Schema(description = "최종 수정일")
    val updatedAt: Instant,
    @field:Schema(description = "조회수 합계")
    val viewCount: Long,
    @field:Schema(description = "좋아요수 합계")
    val likeCount: Long,
    @field:Schema(description = "저장수 합계")
    val saveCount: Long,
) {
    companion object {
        fun from(
            link: Link,
            sourceCompanyUserId: UUID?,
            registrant: UserSummaryResponse?,
            stats: LinkStatsResponse?,
        ): LinkContentDetailResponse {
            val rooms = link.tags.sortedBy { it.name }.map { LinkRoomResponse(requireNotNull(it.id), it.name) }
            return LinkContentDetailResponse(
                id = link.id ?: throw IllegalStateException("링크 ID가 없습니다"),
                title = link.title,
                url = link.url,
                canonicalUrl = link.canonicalUrl ?: LinkUrlNormalizer.toCanonicalUrl(link.url),
                summary = link.summary,
                sourceCompanyUserId = sourceCompanyUserId,
                previewStatus = link.previewStatus,
                registrant = registrant,
                rooms = rooms,
                tags = rooms.map { it.name },
                createdAt = link.createdAt,
                updatedAt = link.updatedAt,
                viewCount = stats?.viewCount ?: 0,
                likeCount = stats?.likeCount ?: 0,
                saveCount = stats?.saveCount ?: 0,
            )
        }
    }
}
