package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import java.util.UUID

interface OrganizationInviteRepository {
    fun save(invite: OrganizationInvite): OrganizationInvite

    fun findById(inviteId: UUID): OrganizationInvite?

    fun findAllByOrganizationIdAndStatus(
        organizationId: UUID,
        status: OrganizationInviteStatus,
    ): List<OrganizationInvite>

    fun findAllByInviteeUserIdAndStatus(
        inviteeUserId: UUID,
        status: OrganizationInviteStatus,
    ): List<OrganizationInvite>
}
