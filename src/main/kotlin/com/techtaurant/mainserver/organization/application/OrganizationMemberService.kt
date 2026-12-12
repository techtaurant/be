package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrganizationMemberService(
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
) {
    @Transactional
    fun updateMemberRole(
        userId: UUID,
        organizationId: UUID,
        targetUserId: UUID,
        role: OrganizationRole,
    ) {
        lockOrganization(organizationId)
        validateAdmin(organizationId, userId)
        val targetMember = getMember(organizationId, targetUserId)
        if (targetMember.role == OrganizationRole.ADMIN && role != OrganizationRole.ADMIN) {
            validateAnotherAdminExists(organizationId)
        }

        targetMember.role = role
        organizationMemberRepository.save(targetMember)
    }

    @Transactional
    fun deleteMember(
        userId: UUID,
        organizationId: UUID,
        targetUserId: UUID,
    ) {
        lockOrganization(organizationId)
        // 본인 탈퇴는 역할과 상관없이 허용하고, 다른 멤버를 내보내는 것만 관리자로 제한한다.
        if (userId != targetUserId) {
            validateAdmin(organizationId, userId)
        }
        val targetMember = getMember(organizationId, targetUserId)
        if (targetMember.role == OrganizationRole.ADMIN) {
            validateAnotherAdminExists(organizationId)
        }

        organizationMemberRepository.deleteByOrganizationIdAndUserId(organizationId, targetUserId)
    }

    // 같은 조직의 역할 변경·내보내기를 조직 행 잠금으로 줄 세운다.
    // 잠그지 않으면 두 관리자가 동시에 서로를 강등하거나 함께 탈퇴할 때 둘 다 관리자 수를 2로 읽어 관리자가 0명이 된다.
    private fun lockOrganization(organizationId: UUID) {
        organizationRepository.findByIdForUpdate(organizationId).orElseThrow { ApiException(OrganizationStatus.ORGANIZATION_NOT_FOUND) }
    }

    private fun validateAdmin(
        organizationId: UUID,
        userId: UUID,
    ) {
        val requester = organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, userId)
        if (requester?.role != OrganizationRole.ADMIN) {
            throw ApiException(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED)
        }
    }

    private fun getMember(
        organizationId: UUID,
        userId: UUID,
    ): OrganizationMember =
        organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, userId)
            ?: throw ApiException(OrganizationStatus.ORGANIZATION_MEMBER_NOT_FOUND)

    private fun validateAnotherAdminExists(organizationId: UUID) {
        val adminCount = organizationMemberRepository.countByOrganizationIdAndRole(organizationId, OrganizationRole.ADMIN)
        if (adminCount <= 1) {
            throw ApiException(OrganizationStatus.ORGANIZATION_LAST_ADMIN_CANNOT_BE_REMOVED)
        }
    }
}
