package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import java.util.UUID

interface OrganizationMemberRepository {
    fun save(member: OrganizationMember): OrganizationMember

    fun findByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    ): OrganizationMember?

    fun findAllByOrganizationId(organizationId: UUID): List<OrganizationMember>

    // 사용자가 멤버인 조직을 가입한 순서대로 돌려준다.
    fun findAllByUserId(userId: UUID): List<OrganizationMember>

    fun findAllByUserIdAndOrganizationIdIn(
        userId: UUID,
        organizationIds: Collection<UUID>,
    ): List<OrganizationMember>

    fun deleteByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    )

    fun countByOrganizationId(organizationId: UUID): Long

    fun countByOrganizationIds(organizationIds: Collection<UUID>): Map<UUID, Long>

    fun countByOrganizationIdAndRole(
        organizationId: UUID,
        role: OrganizationRole,
    ): Long
}
