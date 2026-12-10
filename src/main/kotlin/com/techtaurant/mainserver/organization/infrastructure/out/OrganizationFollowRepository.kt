package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import org.springframework.data.repository.Repository
import java.util.UUID

interface OrganizationFollowRepository : Repository<OrganizationFollow, UUID> {
    fun saveIfAbsent(follow: OrganizationFollow)

    fun deleteByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    )

    fun countByOrganizationId(organizationId: UUID): Long

    fun existsByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    ): Boolean
}
