package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.Organization
import java.util.Optional
import java.util.UUID

interface OrganizationRepository {
    fun save(organization: Organization): Organization

    fun findById(id: UUID): Optional<Organization>

    fun findByIdForUpdate(id: UUID): Optional<Organization>

    fun findAllByIdIn(ids: Collection<UUID>): List<Organization>
}
