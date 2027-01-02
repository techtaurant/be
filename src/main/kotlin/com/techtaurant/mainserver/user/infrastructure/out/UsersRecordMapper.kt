package com.techtaurant.mainserver.user.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.records.UsersRecord
import com.techtaurant.mainserver.user.entity.User

fun UsersRecord.toUser(): User =
    User(
        name = requireNotNull(name),
        email = requireNotNull(email),
        provider = requireNotNull(provider),
        identifier = requireNotNull(identifier),
        role = requireNotNull(role),
        profileImageUrl = profileImageUrl.orEmpty(),
        serviceProfileImageAttachmentId = serviceProfileImageAttachmentId,
        handle = handle,
        bio = bio,
        operatorUserId = operatorUserId,
    ).apply {
        id = requireNotNull(this@toUser.id)
        createdAt = requireNotNull(createdAtUtc).toInstant()
        updatedAt = requireNotNull(updatedAtUtc).toInstant()
    }
