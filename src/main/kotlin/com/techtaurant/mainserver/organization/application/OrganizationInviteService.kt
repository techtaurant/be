package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInviteResponse
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInvitesRequest
import com.techtaurant.mainserver.organization.dto.OrganizationInviteCandidateResponse
import com.techtaurant.mainserver.organization.dto.OrganizationInviteResponse
import com.techtaurant.mainserver.organization.dto.ReceivedOrganizationInviteResponse
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationInviteCandidateState
import com.techtaurant.mainserver.organization.enums.OrganizationInviteResult
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationInviteRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationJoinRequestRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.user.application.UserProfileImageReadService
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant
import java.util.UUID

@Service
class OrganizationInviteService(
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
    private val organizationInviteRepository: OrganizationInviteRepository,
    private val organizationJoinRequestRepository: OrganizationJoinRequestRepository,
    private val userRepository: UserRepository,
    private val userSummaryReadService: UserSummaryReadService,
    private val userProfileImageReadService: UserProfileImageReadService,
    private val notificationWriteService: NotificationWriteService,
) {
    // 같은 조직의 초대 보내기를 조직 행 잠금으로 줄 세운다.
    // 잠그지 않으면 두 관리자가 같은 사용자를 동시에 초대할 때 둘 다 대기 초대가 없다고 읽어 부분 유니크 인덱스 위반(500)이 난다.
    @Transactional
    fun createInvites(
        userId: UUID,
        organizationId: UUID,
        request: CreateOrganizationInvitesRequest,
    ): List<CreateOrganizationInviteResponse> {
        val organization = organizationRepository.getOrganizationForUpdate(organizationId)
        organizationMemberRepository.validateAdmin(organizationId, userId)
        val inviter = getUser(userId)
        val invitees = getUsers(request.inviteeUserIds.distinct())
        val memberUserIds = findMemberUserIds(organizationId)
        val pendingInviteeUserIds = expireOverdueInvitesAndFindPendingInviteeUserIds(organizationId)
        val expiresAt = Instant.now().plus(INVITE_VALID_DURATION)

        val inviteResponses =
            invitees.map { invitee ->
                val inviteeUserId = invitee.id!!
                val result =
                    when (inviteeUserId) {
                        in memberUserIds -> OrganizationInviteResult.ALREADY_MEMBER
                        in pendingInviteeUserIds -> OrganizationInviteResult.ALREADY_INVITED
                        else -> {
                            saveInvite(organization, invitee, inviter, request.role, expiresAt)
                            OrganizationInviteResult.INVITED
                        }
                    }
                CreateOrganizationInviteResponse(inviteeUserId = inviteeUserId, result = result)
            }
        notifyInvitedUsers(userId, organizationId, inviteResponses)
        return inviteResponses
    }

    @Transactional(readOnly = true)
    fun getPendingInvites(
        userId: UUID,
        organizationId: UUID,
    ): List<OrganizationInviteResponse> {
        organizationRepository.getOrganization(organizationId)
        organizationMemberRepository.validateAdmin(organizationId, userId)

        val pendingInvites = findPendingInvites(organizationId)
        val inviteeAndInviterUserIds = pendingInvites.flatMap { listOf(it.invitee.id!!, it.inviter.id!!) }
        val userSummaryByUserId = userSummaryReadService.getUserSummaries(inviteeAndInviterUserIds)

        // 초대를 읽은 뒤 사용자가 삭제되면 초대도 함께 지워지므로, 사용자 요약을 찾지 못한 초대는 목록에서 뺀다.
        return pendingInvites.mapNotNull { invite ->
            val invitee = userSummaryByUserId[invite.invitee.id!!] ?: return@mapNotNull null
            val inviter = userSummaryByUserId[invite.inviter.id!!] ?: return@mapNotNull null
            OrganizationInviteResponse.from(invite = invite, invitee = invitee, inviter = inviter)
        }
    }

    // 초대 보내기와 같은 조직 행 잠금을 잡아 같은 조직의 초대 상태 변경을 줄 세운다.
    @Transactional
    fun cancelInvite(
        userId: UUID,
        organizationId: UUID,
        inviteId: UUID,
    ) {
        organizationRepository.getOrganizationForUpdate(organizationId)
        organizationMemberRepository.validateAdmin(organizationId, userId)

        val invite = organizationInviteRepository.findById(inviteId)
        if (invite == null || invite.organization.id != organizationId || !invite.isPendingAt(Instant.now())) {
            throw ApiException(OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND)
        }

        invite.status = OrganizationInviteStatus.CANCELED
        organizationInviteRepository.save(invite)
    }

    @Transactional(readOnly = true)
    fun getInviteCandidates(
        userId: UUID,
        organizationId: UUID,
        keyword: String,
    ): List<OrganizationInviteCandidateResponse> {
        organizationRepository.getOrganization(organizationId)
        organizationMemberRepository.validateAdmin(organizationId, userId)

        val candidateUserIds = userRepository.findAllByNameOrHandleContaining(keyword, INVITE_CANDIDATE_LIMIT).map { it.id!! }
        val userSummaryByUserId = userSummaryReadService.getUserSummaries(candidateUserIds)
        val memberUserIds = findMemberUserIds(organizationId)
        val pendingInviteeUserIds = findPendingInvites(organizationId).map { it.invitee.id!! }.toSet()
        val pendingRequesterUserIds = findPendingRequesterUserIds(organizationId)

        // 후보를 찾은 뒤 사용자가 삭제되면 사용자 요약을 찾지 못하므로 목록에서 뺀다.
        return candidateUserIds.mapNotNull { candidateUserId ->
            val user = userSummaryByUserId[candidateUserId] ?: return@mapNotNull null
            val state =
                when (candidateUserId) {
                    in memberUserIds -> OrganizationInviteCandidateState.ALREADY_MEMBER
                    in pendingInviteeUserIds -> OrganizationInviteCandidateState.ALREADY_INVITED
                    in pendingRequesterUserIds -> OrganizationInviteCandidateState.ALREADY_REQUESTED
                    else -> OrganizationInviteCandidateState.INVITABLE
                }
            OrganizationInviteCandidateResponse(user = user, state = state)
        }
    }

    @Transactional(readOnly = true)
    fun getReceivedPendingInvites(userId: UUID): List<ReceivedOrganizationInviteResponse> {
        val now = Instant.now()
        val pendingInvites =
            organizationInviteRepository.findAllByInviteeUserIdAndStatus(userId, OrganizationInviteStatus.PENDING)
                .filter { it.isPendingAt(now) }
        val organizationById =
            organizationRepository.findAllByIdIn(pendingInvites.map { it.organization.id!! }.toSet()).associateBy { it.id!! }
        val inviterProfileByUserId =
            userProfileImageReadService.getUserProfileImages(pendingInvites.map { it.inviter.id!! }).associateBy { it.userId }

        // 초대를 읽은 뒤 조직이나 초대한 사용자가 삭제되면 초대도 함께 지워지므로, 찾지 못한 초대는 목록에서 뺀다.
        return pendingInvites.mapNotNull { invite ->
            val organization = organizationById[invite.organization.id!!] ?: return@mapNotNull null
            val inviterProfile = inviterProfileByUserId[invite.inviter.id!!] ?: return@mapNotNull null
            ReceivedOrganizationInviteResponse.from(invite = invite, organization = organization, inviterProfile = inviterProfile)
        }
    }

    @Transactional
    fun acceptInvite(
        userId: UUID,
        inviteId: UUID,
    ) {
        val invite = getPendingInviteOfInvitee(userId, inviteId)

        organizationMemberRepository.save(OrganizationMember(organization = invite.organization, user = invite.invitee, role = invite.role))
        invite.status = OrganizationInviteStatus.ACCEPTED
        organizationInviteRepository.save(invite)
        cancelPendingJoinRequest(invite.organization.id!!, userId)
    }

    @Transactional
    fun declineInvite(
        userId: UUID,
        inviteId: UUID,
    ) {
        val invite = getPendingInviteOfInvitee(userId, inviteId)

        invite.status = OrganizationInviteStatus.DECLINED
        organizationInviteRepository.save(invite)
    }

    // 초대 보내기·취소와 같은 조직 행 잠금을 잡은 뒤 초대를 다시 읽어 상태를 판정한다.
    // 잠그기 전에 읽은 상태로 판정하면 관리자의 취소와 수락이 겹칠 때 취소된 초대로 멤버가 될 수 있다.
    private fun getPendingInviteOfInvitee(
        userId: UUID,
        inviteId: UUID,
    ): OrganizationInvite {
        val organizationId = getInvite(inviteId).organization.id!!
        organizationRepository.getOrganizationForUpdate(organizationId)

        val invite = getInvite(inviteId)
        if (invite.invitee.id != userId) {
            throw ApiException(OrganizationStatus.ORGANIZATION_INVITE_INVITEE_MISMATCH)
        }
        val now = Instant.now()
        if (invite.isExpiredAt(now)) {
            throw ApiException(OrganizationStatus.ORGANIZATION_INVITE_EXPIRED)
        }
        if (!invite.isPendingAt(now)) {
            throw ApiException(OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND)
        }
        return invite
    }

    // 초대 수락으로 멤버가 된 사용자의 대기 가입 요청을 남겨 두면 관리자의 대기 목록에 멤버의 요청이 계속 보이므로 함께 취소한다.
    private fun cancelPendingJoinRequest(
        organizationId: UUID,
        requesterUserId: UUID,
    ) {
        val joinRequest = organizationJoinRequestRepository.findPendingByOrganizationIdAndRequesterUserId(organizationId, requesterUserId)
        if (joinRequest == null || !joinRequest.isPendingAt(Instant.now())) {
            return
        }

        joinRequest.status = OrganizationJoinRequestStatus.CANCELED
        organizationJoinRequestRepository.save(joinRequest)
    }

    private fun getInvite(inviteId: UUID): OrganizationInvite =
        organizationInviteRepository.findById(inviteId) ?: throw ApiException(OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND)

    private fun getUser(userId: UUID): User = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }

    // 없는 사용자 ID가 섞여 있으면 FK 위반(500)이 되므로, 초대를 하나도 만들지 않고 404로 끝낸다.
    private fun getUsers(userIds: List<UUID>): List<User> {
        val userById = userRepository.findAllById(userIds).associateBy { it.id!! }
        return userIds.map { userById[it] ?: throw ApiException(UserStatus.USER_NOT_FOUND) }
    }

    private fun findMemberUserIds(organizationId: UUID): Set<UUID> =
        organizationMemberRepository.findAllByOrganizationId(organizationId).map { it.user.id!! }.toSet()

    private fun findPendingRequesterUserIds(organizationId: UUID): Set<UUID> =
        organizationJoinRequestRepository.findAllPendingByOrganizationId(organizationId, Instant.now()).map { it.requester.id!! }.toSet()

    private fun findPendingInvites(organizationId: UUID): List<OrganizationInvite> {
        val now = Instant.now()
        return organizationInviteRepository.findAllByOrganizationIdAndStatus(organizationId, OrganizationInviteStatus.PENDING)
            .filter { it.isPendingAt(now) }
    }

    // 만료 시각이 지난 PENDING 초대를 그대로 두면 부분 유니크 인덱스에 걸려 같은 사용자를 다시 초대할 수 없으므로, 초대를 보내기 전에 만료로 바꾼다.
    private fun expireOverdueInvitesAndFindPendingInviteeUserIds(organizationId: UUID): Set<UUID> {
        val now = Instant.now()
        val invites = organizationInviteRepository.findAllByOrganizationIdAndStatus(organizationId, OrganizationInviteStatus.PENDING)
        val (pendingInvites, overdueInvites) = invites.partition { it.isPendingAt(now) }
        overdueInvites.forEach { invite ->
            invite.status = OrganizationInviteStatus.EXPIRED
            organizationInviteRepository.save(invite)
        }
        return pendingInvites.map { it.invitee.id!! }.toSet()
    }

    // 이미 멤버이거나 대기 중인 사용자는 이번 요청으로 초대가 생기지 않았으므로 알림을 보내지 않는다.
    private fun notifyInvitedUsers(
        inviterUserId: UUID,
        organizationId: UUID,
        inviteResponses: List<CreateOrganizationInviteResponse>,
    ) {
        val invitedUserIds =
            inviteResponses
                .filter { it.result == OrganizationInviteResult.INVITED }
                .map { it.inviteeUserId }
        if (invitedUserIds.isEmpty()) {
            return
        }

        notificationWriteService.createOrganizationInviteNotification(
            actorUserId = inviterUserId,
            recipientUserIds = invitedUserIds,
            organizationId = organizationId,
        )
    }

    private fun saveInvite(
        organization: Organization,
        invitee: User,
        inviter: User,
        role: OrganizationRole,
        expiresAt: Instant,
    ) {
        organizationInviteRepository.save(
            OrganizationInvite(organization = organization, invitee = invitee, inviter = inviter, role = role, expiresAt = expiresAt),
        )
    }

    companion object {
        private val INVITE_VALID_DURATION: Duration = Duration.ofDays(7)
        private const val INVITE_CANDIDATE_LIMIT = 20
    }
}
