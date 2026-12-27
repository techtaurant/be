package com.techtaurant.mainserver.series.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.user.entity.User
import java.util.UUID

/**
 * 글의 순서 있는 묶음입니다. [organizationId]가 없으면 [creator]의 개인 시리즈입니다.
 */
class Series(
    val creator: User,
    val organizationId: UUID?,
    var title: String,
    var description: String?,
) : EntityBase() {
    companion object {
        const val MAX_TITLE_LENGTH = 40
    }
}
