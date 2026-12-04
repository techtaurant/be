package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import org.springframework.data.repository.Repository
import java.util.UUID

interface OrganizationMemberRepository : Repository<OrganizationMember, UUID> {
    fun save(member: OrganizationMember): OrganizationMember

    fun findByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    ): OrganizationMember?

    fun findAllByOrganizationId(organizationId: UUID): List<OrganizationMember>

    fun countByOrganizationId(organizationId: UUID): Long

    fun countByOrganizationIdAndRole(
        organizationId: UUID,
        role: OrganizationRole,
    ): Long
}
