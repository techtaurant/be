package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.dto.OrganizationJoinRequestResponse
import com.techtaurant.mainserver.organization.entity.OrganizationJoinRequest
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationJoinRequestRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.user.application.UserProfileImageReadService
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
    private val userRepository: UserRepository,
    private val userProfileImageReadService: UserProfileImageReadService,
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
        val requester = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }
        expireOverdueJoinRequestOrThrowIfPending(organizationId, userId)

        organizationJoinRequestRepository.save(
            OrganizationJoinRequest(organization = organization, requester = requester, message = normalizeMessage(message)),
        )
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

    private fun normalizeMessage(rawMessage: String?): String? = rawMessage?.takeIf { it.isNotBlank() }
}
