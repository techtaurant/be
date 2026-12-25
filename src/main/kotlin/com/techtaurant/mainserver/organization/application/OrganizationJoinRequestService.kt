package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.organization.dto.OrganizationJoinRequestResponse
import com.techtaurant.mainserver.organization.entity.OrganizationJoinRequest
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationInviteRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationJoinRequestRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.user.application.UserProfileImageReadService
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class OrganizationJoinRequestService(
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val organizationJoinRequestRepository: OrganizationJoinRequestRepository,
    private val organizationInviteRepository: OrganizationInviteRepository,
    private val userRepository: UserRepository,
    private val userProfileImageReadService: UserProfileImageReadService,
    private val notificationWriteService: NotificationWriteService,
) {
    // 초대와 같은 조직 행 잠금으로 같은 조직의 가입 요청 상태 변경을 줄 세운다.
    // 잠그지 않으면 같은 사용자의 요청이 겹칠 때 둘 다 대기 요청이 없다고 읽어 부분 유니크 인덱스 위반(500)이 난다.
    @Transactional
    fun createJoinRequest(
        userId: UUID,
        organizationId: UUID,
        message: String?,
    ) {
        val organization = organizationRepository.getOrganizationForUpdate(organizationId)
        if (organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, userId) != null) {
            throw ApiException(OrganizationStatus.ORGANIZATION_ALREADY_MEMBER)
        }
        if (!organization.isAcceptingJoinRequests) {
            throw ApiException(OrganizationStatus.ORGANIZATION_NOT_ACCEPTING_JOIN_REQUESTS)
        }
        // 탈퇴한 사용자의 토큰도 인증 필터를 통과하므로 요청을 저장하기 전에 사용자가 있는지 확인한다.
        val requester = getUser(userId)
        expireOverdueJoinRequestOrThrowIfPending(organizationId, userId)

        organizationJoinRequestRepository.save(
            OrganizationJoinRequest(organization = organization, requester = requester, message = normalizeMessage(message)),
        )
        notifyAdminsOfJoinRequest(userId, organizationId)
    }

    // 요청한 사람이 이미 멤버이면 멤버를 다시 등록하거나 알리지 않고 요청만 승인으로 정리한다.
    @Transactional
    fun approveJoinRequest(
        userId: UUID,
        organizationId: UUID,
        joinRequestId: UUID,
    ) {
        val joinRequest = getPendingJoinRequestForAdmin(userId, organizationId, joinRequestId)
        val requesterUserId = joinRequest.requester.id!!
        if (organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, requesterUserId) == null) {
            registerApprovedMember(userId, joinRequest)
        }

        resolveJoinRequest(joinRequest, OrganizationJoinRequestStatus.APPROVED, userId)
    }

    // 거절은 요청한 사람에게 알리지 않는다.
    @Transactional
    fun rejectJoinRequest(
        userId: UUID,
        organizationId: UUID,
        joinRequestId: UUID,
    ) {
        val joinRequest = getPendingJoinRequestForAdmin(userId, organizationId, joinRequestId)

        resolveJoinRequest(joinRequest, OrganizationJoinRequestStatus.REJECTED, userId)
    }

    // 요청 보내기와 같은 조직 행 잠금을 잡아, 관리자의 처리와 취소가 겹쳐도 한쪽만 반영되게 한다.
    @Transactional
    fun cancelMyJoinRequest(
        userId: UUID,
        organizationId: UUID,
    ) {
        organizationRepository.getOrganizationForUpdate(organizationId)

        val joinRequest = organizationJoinRequestRepository.findPendingByOrganizationIdAndRequesterUserId(organizationId, userId)
        if (joinRequest == null || !joinRequest.isPendingAt(Instant.now())) {
            throw ApiException(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND)
        }

        joinRequest.status = OrganizationJoinRequestStatus.CANCELED
        organizationJoinRequestRepository.save(joinRequest)
    }

    @Transactional(readOnly = true)
    fun getPendingJoinRequests(
        userId: UUID,
        organizationId: UUID,
    ): List<OrganizationJoinRequestResponse> {
        organizationRepository.getOrganization(organizationId)
        organizationMemberRepository.validateAdmin(organizationId, userId)

        val pendingJoinRequests = organizationJoinRequestRepository.findAllPendingByOrganizationId(organizationId, Instant.now())
        val requesterUserIds = pendingJoinRequests.map { it.requester.id!! }
        val profileByUserId = userProfileImageReadService.getUserProfileImages(requesterUserIds).associateBy { it.userId }

        // 요청을 읽은 뒤 사용자가 삭제되면 요청도 함께 지워지므로, 프로필을 찾지 못한 요청은 목록에서 뺀다.
        return pendingJoinRequests.mapNotNull { joinRequest ->
            val requesterProfile = profileByUserId[joinRequest.requester.id!!] ?: return@mapNotNull null
            OrganizationJoinRequestResponse.from(joinRequest = joinRequest, requesterProfile = requesterProfile)
        }
    }

    // 처리 기한이 지난 PENDING 요청을 그대로 두면 부분 유니크 인덱스에 걸려 다시 요청할 수 없으므로, 새 요청을 저장하기 전에 만료로 바꾼다.
    private fun expireOverdueJoinRequestOrThrowIfPending(
        organizationId: UUID,
        requesterUserId: UUID,
    ) {
        val joinRequest =
            organizationJoinRequestRepository.findPendingByOrganizationIdAndRequesterUserId(
                organizationId,
                requesterUserId,
            ) ?: return
        if (joinRequest.isPendingAt(Instant.now())) {
            throw ApiException(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_ALREADY_EXISTS)
        }

        joinRequest.status = OrganizationJoinRequestStatus.EXPIRED
        organizationJoinRequestRepository.save(joinRequest)
    }

    // 요청 보내기·취소와 같은 조직 행 잠금을 잡은 뒤 요청을 읽어야, 요청한 사람의 취소나 다른 관리자의 처리와 겹쳤을 때 이미 바뀐 상태로 판정한다.
    // 승인·거절된 요청은 다시 처리할 수 없다고 알리고, 취소됐거나 처리 기한이 지난 요청은 대기 요청이 없는 것으로 본다.
    private fun getPendingJoinRequestForAdmin(
        userId: UUID,
        organizationId: UUID,
        joinRequestId: UUID,
    ): OrganizationJoinRequest {
        organizationRepository.getOrganizationForUpdate(organizationId)
        organizationMemberRepository.validateAdmin(organizationId, userId)

        val joinRequest = organizationJoinRequestRepository.findById(joinRequestId)
        if (joinRequest == null || joinRequest.organization.id != organizationId) {
            throw ApiException(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND)
        }
        if (joinRequest.status in RESOLVED_STATUSES) {
            throw ApiException(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_ALREADY_RESOLVED)
        }
        if (!joinRequest.isPendingAt(Instant.now())) {
            throw ApiException(OrganizationStatus.ORGANIZATION_JOIN_REQUEST_NOT_FOUND)
        }
        return joinRequest
    }

    // 승인으로 멤버가 된 사용자의 대기 초대를 남겨 두면 그 초대를 수락할 때 멤버를 중복 등록하려다 실패(500)하므로 함께 취소한다.
    private fun registerApprovedMember(
        adminUserId: UUID,
        joinRequest: OrganizationJoinRequest,
    ) {
        val organizationId = joinRequest.organization.id!!
        val requesterUserId = joinRequest.requester.id!!
        organizationMemberRepository.save(
            OrganizationMember(organization = joinRequest.organization, user = joinRequest.requester, role = OrganizationRole.MEMBER),
        )
        cancelPendingInvites(organizationId, requesterUserId)

        notificationWriteService.createOrganizationJoinApprovedNotification(
            actorUserId = adminUserId,
            recipientUserId = requesterUserId,
            organizationId = organizationId,
        )
    }

    private fun cancelPendingInvites(
        organizationId: UUID,
        inviteeUserId: UUID,
    ) {
        val now = Instant.now()
        organizationInviteRepository.findAllByOrganizationIdAndStatus(organizationId, OrganizationInviteStatus.PENDING)
            .filter { it.invitee.id == inviteeUserId && it.isPendingAt(now) }
            .forEach { invite ->
                invite.status = OrganizationInviteStatus.CANCELED
                organizationInviteRepository.save(invite)
            }
    }

    private fun resolveJoinRequest(
        joinRequest: OrganizationJoinRequest,
        status: OrganizationJoinRequestStatus,
        adminUserId: UUID,
    ) {
        joinRequest.status = status
        joinRequest.resolver = getUser(adminUserId)
        joinRequest.resolvedAt = Instant.now()
        organizationJoinRequestRepository.save(joinRequest)
    }

    // 사용자가 삭제되면 멤버 행도 함께 지워져 관리자가 없는 조직이 생길 수 있으므로, 알릴 관리자가 없으면 알림을 만들지 않는다.
    private fun notifyAdminsOfJoinRequest(
        requesterUserId: UUID,
        organizationId: UUID,
    ) {
        val adminUserIds =
            organizationMemberRepository.findAllByOrganizationId(organizationId)
                .filter { it.role == OrganizationRole.ADMIN }
                .map { it.user.id!! }
        if (adminUserIds.isEmpty()) {
            return
        }

        notificationWriteService.createOrganizationJoinRequestedNotification(
            actorUserId = requesterUserId,
            recipientUserIds = adminUserIds,
            organizationId = organizationId,
        )
    }

    private fun getUser(userId: UUID): User = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }

    private fun normalizeMessage(rawMessage: String?): String? = rawMessage?.takeIf { it.isNotBlank() }

    companion object {
        private val RESOLVED_STATUSES = setOf(OrganizationJoinRequestStatus.APPROVED, OrganizationJoinRequestStatus.REJECTED)
    }
}
