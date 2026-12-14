package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import java.util.UUID

interface OrganizationInviteRepository {
    fun save(invite: OrganizationInvite): OrganizationInvite

    fun findById(inviteId: UUID): OrganizationInvite?
}
