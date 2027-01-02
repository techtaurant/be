package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import java.util.UUID

interface OrganizationFollowRepository {
    fun saveIfAbsent(follow: OrganizationFollow)

    fun deleteByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    )

    fun countByOrganizationId(organizationId: UUID): Long

    fun countByOrganizationIds(organizationIds: Collection<UUID>): Map<UUID, Long>

    fun findFollowerIdsByOrganizationId(organizationId: UUID): List<UUID>

    fun findOrganizationIdsByUserId(userId: UUID): List<UUID>

    fun existsByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    ): Boolean
}
