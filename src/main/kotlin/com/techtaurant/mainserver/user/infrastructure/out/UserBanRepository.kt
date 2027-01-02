package com.techtaurant.mainserver.user.infrastructure.out

import com.techtaurant.mainserver.user.entity.UserBan
import java.util.UUID

interface UserBanRepository {
    fun save(userBan: UserBan): UserBan

    fun delete(userBan: UserBan)

    fun deleteAllInBatch()

    fun findByUserIdAndBannedUserId(
        userId: UUID,
        bannedUserId: UUID,
    ): UserBan?

    fun findAllByUserIdOrderByCreatedAtDesc(userId: UUID): List<UserBan>

    fun findBannedUserIdsByUserId(userId: UUID): List<UUID>

    fun existsBanBetween(
        userId: UUID,
        otherUserIds: Collection<UUID>,
    ): Boolean
}
