package com.techtaurant.mainserver.user.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.UserFollows.Companion.USER_FOLLOWS
import com.techtaurant.mainserver.jooq.tables.Users.Companion.USERS
import com.techtaurant.mainserver.jooq.tables.records.UsersRecord
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.enums.UserRole
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class UserFollowJooqRepository(
    private val dsl: DSLContext,
) : UserFollowRepository {
    private val follower = USERS.`as`("follower")
    private val following = USERS.`as`("following")

    override fun save(userFollow: UserFollow): UserFollow {
        val now = Instant.now()
        val id = userFollow.id ?: UuidCreator.getTimeOrderedEpoch().also { userFollow.id = it }
        dsl.insertInto(USER_FOLLOWS)
            .set(USER_FOLLOWS.ID, id)
            .set(USER_FOLLOWS.FOLLOWER_ID, requireNotNull(userFollow.follower.id))
            .set(USER_FOLLOWS.FOLLOWING_ID, requireNotNull(userFollow.following.id))
            .set(USER_FOLLOWS.CREATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
            .set(USER_FOLLOWS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
            .execute()
        userFollow.createdAt = now
        userFollow.updatedAt = now
        return userFollow
    }

    override fun delete(userFollow: UserFollow) {
        userFollow.id?.let { dsl.deleteFrom(USER_FOLLOWS).where(USER_FOLLOWS.ID.eq(it)).execute() }
    }

    override fun deleteAllInBatch() {
        dsl.deleteFrom(USER_FOLLOWS).execute()
    }

    override fun deleteMutualFollows(
        firstUserId: UUID,
        secondUserId: UUID,
    ): Int =
        dsl.deleteFrom(USER_FOLLOWS)
            .where(
                USER_FOLLOWS.FOLLOWER_ID.eq(firstUserId).and(USER_FOLLOWS.FOLLOWING_ID.eq(secondUserId))
                    .or(USER_FOLLOWS.FOLLOWER_ID.eq(secondUserId).and(USER_FOLLOWS.FOLLOWING_ID.eq(firstUserId))),
            )
            .execute()

    override fun findByFollowerIdAndFollowingId(
        followerId: UUID,
        followingId: UUID,
    ): UserFollow? = fetchUserFollows(USER_FOLLOWS.FOLLOWER_ID.eq(followerId).and(USER_FOLLOWS.FOLLOWING_ID.eq(followingId))).firstOrNull()

    override fun countByFollowerId(followerId: UUID): Long = dsl.fetchCount(USER_FOLLOWS, USER_FOLLOWS.FOLLOWER_ID.eq(followerId)).toLong()

    override fun countByFollowingId(followingId: UUID): Long =
        dsl.fetchCount(USER_FOLLOWS, USER_FOLLOWS.FOLLOWING_ID.eq(followingId)).toLong()

    override fun findAllByFollowerIdOrderByCreatedAtDesc(followerId: UUID): List<UserFollow> =
        fetchUserFollows(USER_FOLLOWS.FOLLOWER_ID.eq(followerId), USER_FOLLOWS.CREATED_AT_UTC.desc())

    override fun findAllByFollowingIdOrderByCreatedAtDesc(followingId: UUID): List<UserFollow> =
        fetchUserFollows(USER_FOLLOWS.FOLLOWING_ID.eq(followingId), USER_FOLLOWS.CREATED_AT_UTC.desc())

    override fun findFollowerIdsByFollowingId(followingId: UUID): List<UUID> =
        dsl.select(USER_FOLLOWS.FOLLOWER_ID)
            .from(USER_FOLLOWS)
            .where(USER_FOLLOWS.FOLLOWING_ID.eq(followingId))
            .orderBy(USER_FOLLOWS.CREATED_AT_UTC.desc())
            .fetch(USER_FOLLOWS.FOLLOWER_ID)
            .filterNotNull()

    // 팔로우 쌍은 유니크하므로 두 방향 팔로우가 모두 있을 때만 두 행이 나온다.
    override fun existsMutualFollow(
        firstUserId: UUID,
        secondUserId: UUID,
    ): Boolean {
        val followCountBetweenUsers =
            dsl.fetchCount(
                USER_FOLLOWS,
                USER_FOLLOWS.FOLLOWER_ID.eq(firstUserId).and(USER_FOLLOWS.FOLLOWING_ID.eq(secondUserId))
                    .or(USER_FOLLOWS.FOLLOWER_ID.eq(secondUserId).and(USER_FOLLOWS.FOLLOWING_ID.eq(firstUserId))),
            )
        return followCountBetweenUsers == 2
    }

    // 사용자가 팔로우하는 사람 중 사용자를 되돌려 팔로우하는 사람만 남긴다.
    override fun findMutualFollowUserIds(userId: UUID): List<UUID> {
        val followBack = USER_FOLLOWS.`as`("follow_back")
        return dsl.select(USER_FOLLOWS.FOLLOWING_ID)
            .from(USER_FOLLOWS)
            .join(followBack)
            .on(followBack.FOLLOWER_ID.eq(USER_FOLLOWS.FOLLOWING_ID))
            .and(followBack.FOLLOWING_ID.eq(USER_FOLLOWS.FOLLOWER_ID))
            .where(USER_FOLLOWS.FOLLOWER_ID.eq(userId))
            .orderBy(USER_FOLLOWS.CREATED_AT_UTC.desc(), USER_FOLLOWS.FOLLOWING_ID.desc())
            .fetch(USER_FOLLOWS.FOLLOWING_ID)
            .filterNotNull()
    }

    private fun fetchUserFollows(
        condition: Condition,
        vararg orderBy: org.jooq.SortField<*>,
    ): List<UserFollow> =
        dsl.select(USER_FOLLOWS.asterisk(), follower.asterisk(), following.asterisk())
            .from(USER_FOLLOWS)
            .join(follower)
            .on(USER_FOLLOWS.FOLLOWER_ID.eq(follower.ID))
            .join(following)
            .on(USER_FOLLOWS.FOLLOWING_ID.eq(following.ID))
            .where(condition)
            .orderBy(orderBy.asList())
            .fetch()
            .map(::toUserFollow)

    private fun toUserFollow(record: Record): UserFollow {
        val followRecord = record.into(USER_FOLLOWS)
        return UserFollow(record.into(follower).toUser(), record.into(following).toUser()).apply {
            id = requireNotNull(followRecord.id)
            createdAt = requireNotNull(followRecord.createdAtUtc).toInstant()
            updatedAt = requireNotNull(followRecord.updatedAtUtc).toInstant()
        }
    }

    private fun UsersRecord.toUser(): User =
        User(
            name = requireNotNull(name),
            email = requireNotNull(email),
            provider = OAuthProvider.valueOf(requireNotNull(provider)),
            identifier = requireNotNull(identifier),
            role = UserRole.valueOf(requireNotNull(role)),
            profileImageUrl = profileImageUrl.orEmpty(),
            serviceProfileImageAttachmentId = serviceProfileImageAttachmentId,
        ).apply {
            id = requireNotNull(this@toUser.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }
}
