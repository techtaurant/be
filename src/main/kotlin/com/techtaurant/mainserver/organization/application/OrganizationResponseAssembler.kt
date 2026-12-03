package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class OrganizationResponseAssembler(
    private val organizationMemberRepository: OrganizationMemberRepository,
) {
    fun assemble(
        organizationId: UUID,
        organization: Organization,
        viewerId: UUID?,
    ): OrganizationResponse {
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
