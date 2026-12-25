package com.techtaurant.mainserver.organization

import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.user.entity.User
import java.time.Instant
import java.util.UUID

fun OrganizationMemberRepository.saveTestMember(
    organization: Organization,
    user: User,
    role: OrganizationRole,
    joinedAt: Instant = Instant.now(),
    memberId: UUID? = null,
): OrganizationMember =
    save(
        OrganizationMember(organization = organization, user = user, role = role).apply {
            id = memberId
            createdAt = joinedAt
        },
    )
