package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInviteResponse
import com.techtaurant.mainserver.organization.dto.CreateOrganizationInvitesRequest
import com.techtaurant.mainserver.organization.dto.OrganizationInviteCandidateResponse
import com.techtaurant.mainserver.organization.dto.OrganizationInviteResponse
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import com.techtaurant.mainserver.organization.enums.OrganizationInviteCandidateState
import com.techtaurant.mainserver.organization.enums.OrganizationInviteResult
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationInviteRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.user.application.UserProfileImageReadService
import com.techtaurant.mainserver.user.application.UserReadService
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
    private val userRepository: UserRepository,
    private val userReadService: UserReadService,
    private val userProfileImageReadService: UserProfileImageReadService,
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

        return invitees.map { invitee ->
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
    }

    @Transactional(readOnly = true)
    fun getPendingInvites(
        userId: UUID,
        organizationId: UUID,
    ): List<OrganizationInviteResponse> {
        organizationRepository.getOrganization(organizationId)
        organizationMemberRepository.validateAdmin(organizationId, userId)

        val pendingInvites = findPendingInvites(organizationId)
        val profileUserIds = pendingInvites.flatMap { listOf(it.invitee.id!!, it.inviter.id!!) }
        val profileByUserId = userProfileImageReadService.getUserProfileImages(profileUserIds).associateBy { it.userId }

        // 초대를 읽은 뒤 사용자가 삭제되면 초대도 함께 지워지므로, 프로필을 찾지 못한 초대는 목록에서 뺀다.
        return pendingInvites.mapNotNull { invite ->
            val inviteeProfile = profileByUserId[invite.invitee.id!!] ?: return@mapNotNull null
            val inviterProfile = profileByUserId[invite.inviter.id!!] ?: return@mapNotNull null
            OrganizationInviteResponse.from(invite = invite, inviteeProfile = inviteeProfile, inviterProfile = inviterProfile)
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
        name: String,
    ): List<OrganizationInviteCandidateResponse> {
        organizationRepository.getOrganization(organizationId)
        organizationMemberRepository.validateAdmin(organizationId, userId)

        val users = userReadService.searchByName(name)
        val memberUserIds = findMemberUserIds(organizationId)
        val pendingInviteeUserIds = findPendingInvites(organizationId).map { it.invitee.id!! }.toSet()

        return users.map { user ->
            val state =
                when (user.id) {
                    in memberUserIds -> OrganizationInviteCandidateState.ALREADY_MEMBER
                    in pendingInviteeUserIds -> OrganizationInviteCandidateState.ALREADY_INVITED
                    else -> OrganizationInviteCandidateState.INVITABLE
                }
            OrganizationInviteCandidateResponse(userId = user.id, name = user.name, profileImageUrl = user.profileImageUrl, state = state)
        }
    }

    private fun getUser(userId: UUID): User = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }

    // 없는 사용자 ID가 섞여 있으면 FK 위반(500)이 되므로, 초대를 하나도 만들지 않고 404로 끝낸다.
    private fun getUsers(userIds: List<UUID>): List<User> {
        val userById = userRepository.findAllById(userIds).associateBy { it.id!! }
        return userIds.map { userById[it] ?: throw ApiException(UserStatus.USER_NOT_FOUND) }
    }

    private fun findMemberUserIds(organizationId: UUID): Set<UUID> =
        organizationMemberRepository.findAllByOrganizationId(organizationId).map { it.user.id!! }.toSet()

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
    }
}
