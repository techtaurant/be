package com.techtaurant.mainserver.organization.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.user.entity.User

class OrganizationFollow(
    val organization: Organization,
    val user: User,
) : EntityBase()
