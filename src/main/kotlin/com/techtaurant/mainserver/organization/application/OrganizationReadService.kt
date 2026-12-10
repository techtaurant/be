package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrganizationReadService(
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val organizationFollowRepository: OrganizationFollowRepository,
    private val attachmentService: AttachmentService,
) {
    @Transactional(readOnly = true)
    fun getOrganization(
        organizationId: UUID,
        viewerId: UUID?,
    ): OrganizationResponse {
        val organization =
            organizationRepository.findById(organizationId).orElseThrow { ApiException(OrganizationStatus.ORGANIZATION_NOT_FOUND) }
        val memberCount = organizationMemberRepository.countByOrganizationId(organizationId)
        val viewerRole = findViewerRole(organizationId, viewerId)
        val logoUrl = findLogoUrl(organization)
        val followerCount = organizationFollowRepository.countByOrganizationId(organizationId)
        val isFollowing = isViewerFollowing(organizationId, viewerId)

        return OrganizationResponse.from(
            organization = organization,
            logoUrl = logoUrl,
            memberCount = memberCount,
            viewerRole = viewerRole,
            followerCount = followerCount,
            isFollowing = isFollowing,
        )
    }

    private fun findViewerRole(
        organizationId: UUID,
        viewerId: UUID?,
    ): OrganizationRole? {
        if (viewerId == null) {
            return null
        }

        val viewerMembership = organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, viewerId)
        return viewerMembership?.role
    }

    private fun isViewerFollowing(
        organizationId: UUID,
        viewerId: UUID?,
    ): Boolean {
        if (viewerId == null) {
            return false
        }

        return organizationFollowRepository.existsByOrganizationIdAndUserId(organizationId, viewerId)
    }

    private fun findLogoUrl(organization: Organization): String? {
        val logoAttachmentId = organization.logoAttachmentId ?: return null
        val organizationId = organization.id ?: throw ApiException(DefaultStatus.SERVER_ERROR, "조회한 조직에 ID가 채워지지 않았습니다")

        val downloadUrlByAttachmentId =
            attachmentService.generatePresignedDownloadUrlMapByReference(organizationId, AttachmentReferenceType.ORGANIZATION)
        return downloadUrlByAttachmentId[logoAttachmentId]
    }
}
