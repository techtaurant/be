package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrganizationReadService(
    private val organizationRepository: OrganizationRepository,
    private val organizationMemberRepository: OrganizationMemberRepository,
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

        return OrganizationResponse.from(
            organizationId = organizationId,
            organization = organization,
            memberCount = memberCount,
            viewerRole = viewerRole,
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
}
