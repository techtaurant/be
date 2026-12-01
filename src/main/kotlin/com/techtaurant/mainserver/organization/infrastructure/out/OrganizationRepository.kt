package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.Organization
import org.springframework.data.repository.Repository
import java.util.Optional
import java.util.UUID

interface OrganizationRepository : Repository<Organization, UUID>, OrganizationRepositoryCustom {
    override fun save(organization: Organization): Organization

    override fun findById(id: UUID): Optional<Organization>
}
