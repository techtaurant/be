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
) : EntityBase() {
    // 만료는 배치 없이 읽는 시점에 판정하므로, 상태가 PENDING이어도 만료 시각이 지났으면 대기 중이 아니다.
    fun isPendingAt(now: Instant): Boolean = status == OrganizationInviteStatus.PENDING && expiresAt.isAfter(now)

    // 만료로 바뀐 초대뿐 아니라, 아직 PENDING이지만 만료 시각이 지난 초대도 만료로 본다.
    fun isExpiredAt(now: Instant): Boolean =
        status == OrganizationInviteStatus.EXPIRED || (status == OrganizationInviteStatus.PENDING && !expiresAt.isAfter(now))
}
