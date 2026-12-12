package com.techtaurant.mainserver.organization.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.user.entity.User
import java.time.Instant

/**
 * 조직 초대 엔티티
 * 초대받은 사용자가 [expiresAt] 전에 수락하면 [role] 역할의 멤버가 된다. 처리된 초대는 상태만 바뀐 채 이력으로 남는다.
 */
class OrganizationInvite(
    val organization: Organization,
    val invitee: User,
    val inviter: User,
    val role: OrganizationRole,
    val expiresAt: Instant,
    var status: OrganizationInviteStatus = OrganizationInviteStatus.PENDING,
) : EntityBase()
