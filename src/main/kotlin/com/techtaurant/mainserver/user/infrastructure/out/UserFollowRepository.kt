package com.techtaurant.mainserver.user.infrastructure.out

import com.techtaurant.mainserver.user.entity.UserFollow
import java.util.UUID

interface UserFollowRepository {
    fun save(userFollow: UserFollow): UserFollow

    fun delete(userFollow: UserFollow)

    fun deleteAllInBatch()

    fun deleteMutualFollows(
        firstUserId: UUID,
        secondUserId: UUID,
    ): Int

    fun findByFollowerIdAndFollowingId(
        followerId: UUID,
        followingId: UUID,
    ): UserFollow?

    fun countByFollowerId(followerId: UUID): Long

    fun countByFollowingId(followingId: UUID): Long

    fun countByFollowingIds(followingIds: Collection<UUID>): Map<UUID, Long>

    fun findAllByFollowerIdOrderByCreatedAtDesc(followerId: UUID): List<UserFollow>

    fun findAllByFollowingIdOrderByCreatedAtDesc(followingId: UUID): List<UserFollow>

    fun findFollowerIdsByFollowingId(followingId: UUID): List<UUID>

    // 두 사용자가 서로를 팔로우하고 있을 때만 true다. 한쪽만 팔로우하면 false다.
    fun existsMutualFollow(
        firstUserId: UUID,
        secondUserId: UUID,
    ): Boolean

    // 사용자와 서로 팔로우하는 사용자 ID를 그 사용자가 최근에 팔로우한 순서대로 돌려준다.
    fun findMutualFollowUserIds(userId: UUID): List<UUID>
}
