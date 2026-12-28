package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.OrganizationJoinRequest
import java.time.Instant
import java.util.UUID

interface OrganizationJoinRequestRepository {
    fun save(joinRequest: OrganizationJoinRequest): OrganizationJoinRequest

    fun findById(joinRequestId: UUID): OrganizationJoinRequest?

    fun findAllPendingByOrganizationId(
        organizationId: UUID,
        now: Instant,
    ): List<OrganizationJoinRequest>

    fun findPendingByOrganizationIdAndRequesterUserId(
        organizationId: UUID,
        requesterUserId: UUID,
    ): OrganizationJoinRequest?
}
