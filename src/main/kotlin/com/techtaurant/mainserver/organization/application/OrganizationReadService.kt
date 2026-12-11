package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.organization.dto.OrganizationMemberResponse
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.user.application.UserProfileImageReadService
import com.techtaurant.mainserver.user.dto.UserProfileImageResponse
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrganizationReadService(
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val organizationFollowRepository: OrganizationFollowRepository,
    private val attachmentService: AttachmentService,
    private val userProfileImageReadService: UserProfileImageReadService,
) {
    @Transactional(readOnly = true)
    fun getOrganization(
        organizationId: UUID,
        viewerId: UUID?,
    ): OrganizationResponse {
        val organization = organizationRepository.getOrganization(organizationId)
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

    @Transactional(readOnly = true)
    fun getMembers(organizationId: UUID): List<OrganizationMemberResponse> {
        organizationRepository.getOrganization(organizationId)

        val members = organizationMemberRepository.findAllByOrganizationId(organizationId)
        val userIds = members.map { it.user.id!! }
        val profileByUserId = userProfileImageReadService.getUserProfileImages(userIds).associateBy { it.userId }

        return toMemberResponses(members = members, profileByUserId = profileByUserId)
    }

    // 멤버를 읽은 뒤 사용자가 삭제되면 멤버도 함께 지워지므로, 프로필을 찾지 못한 멤버는 목록에서 뺀다.
    private fun toMemberResponses(
        members: List<OrganizationMember>,
        profileByUserId: Map<UUID, UserProfileImageResponse>,
    ): List<OrganizationMemberResponse> =
        members.mapNotNull { member ->
            val profile = profileByUserId[member.user.id!!] ?: return@mapNotNull null
            OrganizationMemberResponse.from(member = member, profile = profile)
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
        val organizationId = organization.id!!

        val downloadUrlByAttachmentId =
            attachmentService.generatePresignedDownloadUrlMapByReference(organizationId, AttachmentReferenceType.ORGANIZATION)
        return downloadUrlByAttachmentId[logoAttachmentId]
    }
}
