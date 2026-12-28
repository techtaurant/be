package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.attachment.application.AttachmentService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.dto.OrganizationMemberResponse
import com.techtaurant.mainserver.organization.dto.OrganizationNameAvailabilityResponse
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.organization.dto.UserOrganizationResponse
import com.techtaurant.mainserver.organization.dto.normalizeOrganizationName
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationJoinRequestRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.post.application.PostOrganizationResolver
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.application.UserProfileImageReadService
import com.techtaurant.mainserver.user.dto.UserProfileImageResponse
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class OrganizationReadService(
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val organizationFollowRepository: OrganizationFollowRepository,
    private val organizationJoinRequestRepository: OrganizationJoinRequestRepository,
    private val attachmentService: AttachmentService,
    private val userProfileImageReadService: UserProfileImageReadService,
    private val userRepository: UserRepository,
    private val postOrganizationResolver: PostOrganizationResolver,
    private val postRepository: PostRepository,
) {
    @Transactional(readOnly = true)
    fun getOrganization(
        organizationId: UUID,
        viewerId: UUID?,
    ): OrganizationResponse {
        val organization = organizationRepository.getOrganization(organizationId)
        val postCount = postRepository.countVisiblePostsByOrganizationIds(listOf(organizationId), viewerId).getValue(organizationId)
        val memberCount = organizationMemberRepository.countByOrganizationId(organizationId)
        val viewerRole = findViewerRole(organizationId, viewerId)
        val logoUrl = findLogoUrl(organization)
        val followerCount = organizationFollowRepository.countByOrganizationId(organizationId)
        val isFollowing = isViewerFollowing(organizationId, viewerId)
        val viewerJoinRequestStatus = findViewerJoinRequestStatus(organizationId, viewerId)

        return OrganizationResponse.from(
            organization = organization,
            logoUrl = logoUrl,
            postCount = postCount,
            memberCount = memberCount,
            viewerRole = viewerRole,
            followerCount = followerCount,
            isFollowing = isFollowing,
            viewerJoinRequestStatus = viewerJoinRequestStatus,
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

    // 관리자인 조직을 먼저 두고, 같은 역할 안에서는 가입한 순서를 유지한다.
    @Transactional(readOnly = true)
    fun getUserOrganizations(userId: UUID): List<UserOrganizationResponse> {
        if (!userRepository.existsById(userId)) {
            throw ApiException(UserStatus.USER_NOT_FOUND)
        }

        val memberships = organizationMemberRepository.findAllByUserId(userId).sortedBy { it.role != OrganizationRole.ADMIN }
        val organizationById = postOrganizationResolver.resolveByOrganizationIds(memberships.map { it.organization.id!! })
        // 멤버십을 읽은 뒤 조직이 삭제되면 멤버십도 함께 지워지므로, 조직을 찾지 못한 멤버십은 뺀다.
        return memberships.mapNotNull { membership ->
            val organization = organizationById[membership.organization.id!!] ?: return@mapNotNull null
            UserOrganizationResponse.from(organization, membership.role)
        }
    }

    // 조직 생성·수정이 저장하는 이름과 같은 정리 함수를 거쳐, 이름 유니크 인덱스와 같은 기준으로 비교한다.
    @Transactional(readOnly = true)
    fun getNameAvailability(
        name: String,
        excludeOrganizationId: UUID?,
    ): OrganizationNameAvailabilityResponse {
        val isTaken = organizationRepository.existsByNameIgnoreCase(normalizeOrganizationName(name), excludeOrganizationId)
        return OrganizationNameAvailabilityResponse(isAvailable = !isTaken)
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

    // 처리 기한이 지난 PENDING 요청은 다시 요청할 수 있으므로 대기 중으로 알리지 않는다.
    private fun findViewerJoinRequestStatus(
        organizationId: UUID,
        viewerId: UUID?,
    ): OrganizationJoinRequestStatus? {
        if (viewerId == null) {
            return null
        }

        val joinRequest = organizationJoinRequestRepository.findPendingByOrganizationIdAndRequesterUserId(organizationId, viewerId)
        return joinRequest?.takeIf { it.isPendingAt(Instant.now()) }?.status
    }

    private fun findLogoUrl(organization: Organization): String? {
        val logoAttachmentId = organization.logoAttachmentId ?: return null
        val organizationId = organization.id!!

        val downloadUrlByAttachmentId =
            attachmentService.generatePresignedDownloadUrlMapByReference(organizationId, AttachmentReferenceType.ORGANIZATION)
        return downloadUrlByAttachmentId[logoAttachmentId]
    }
}
