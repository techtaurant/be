package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.dto.PostOrganizationResponse
import com.techtaurant.mainserver.post.entity.Post
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * 게시물 응답에 붙일 조직 이름과 로고 URL을 조직 ID별로 모아 조회합니다.
 *
 * 목록의 글마다 조직을 따로 읽지 않도록 글들이 가리키는 조직과 그 로고 첨부를 한 번에 읽고,
 * presigned URL은 조직이 현재 로고로 지정한 첨부에만 발급합니다. 개인 글만 있으면 아무것도 조회하지 않습니다.
 */
@Component
class PostOrganizationResolver(
    private val organizationRepository: OrganizationRepository,
    private val attachmentService: AttachmentService,
) {
    fun resolve(posts: List<Post>): Map<UUID, PostOrganizationResponse> =
        resolveByOrganizationIds(posts.mapNotNull { it.organizationId }.distinct())

    // 시리즈처럼 글이 아닌 대상에 붙일 조직 칩도 같은 방식으로 만든다.
    fun resolveByOrganizationIds(organizationIds: List<UUID>): Map<UUID, PostOrganizationResponse> {
        if (organizationIds.isEmpty()) {
            return emptyMap()
        }

        val organizations = organizationRepository.findAllByIdIn(organizationIds)
        val logoAttachmentIds = organizations.mapNotNull { it.logoAttachmentId }.toSet()
        val logoAttachments =
            attachmentService
                .getConfirmedAttachmentsByReferenceIds(organizationIds, AttachmentReferenceType.ORGANIZATION)
                .values
                .flatten()
                .filter { it.id in logoAttachmentIds }
        val logoUrlByAttachmentId = attachmentService.generatePresignedDownloadUrlMapByAttachments(logoAttachments)

        return organizations.associate { organization ->
            val logoUrl = organization.logoAttachmentId?.let { logoUrlByAttachmentId[it] }
            organization.id!! to PostOrganizationResponse.from(organization, logoUrl)
        }
    }
}
