package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.dto.OrganizationResponse
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class OrganizationReadService(
    private val organizationRepository: OrganizationRepository,
    private val organizationResponseAssembler: OrganizationResponseAssembler,
) {
    @Transactional(readOnly = true)
    fun getOrganization(
        organizationId: UUID,
        viewerId: UUID?,
    ): OrganizationResponse {
        val organization =
            organizationRepository.findById(organizationId).orElseThrow { ApiException(OrganizationStatus.ORGANIZATION_NOT_FOUND) }

        return organizationResponseAssembler.assemble(organizationId = organizationId, organization = organization, viewerId = viewerId)
    }
}
