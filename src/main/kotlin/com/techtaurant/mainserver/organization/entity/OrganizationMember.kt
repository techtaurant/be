package com.techtaurant.mainserver.organization.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.user.entity.User

/**
 * 조직 멤버 엔티티
 * 조직에 가입한 시각은 [createdAt]이다.
 */
class OrganizationMember(
    val organization: Organization,
    val user: User,
    var role: OrganizationRole,
) : EntityBase()
