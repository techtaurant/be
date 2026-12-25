package com.techtaurant.mainserver.user.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("맞팔로우 확인 쿼리 통합 테스트")
class UserFollowMutualFollowTest : IntegrationTest() {
    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    @DisplayName("두 사용자가 서로 팔로우하면 어느 쪽에서 물어도 맞팔로우다")
    fun mutualFollowIsTrueInBothDirections() {
        // Given
        val firstUser = userRepository.saveTestUser()
        val secondUser = userRepository.saveTestUser()
        follow(firstUser, secondUser)
        follow(secondUser, firstUser)

        // When
        val isMutualFromFirst = userFollowRepository.existsMutualFollow(firstUser.id!!, secondUser.id!!)
        val isMutualFromSecond = userFollowRepository.existsMutualFollow(secondUser.id!!, firstUser.id!!)

        // Then
        assertThat(isMutualFromFirst).isTrue()
        assertThat(isMutualFromSecond).isTrue()
    }

    @Test
    @DisplayName("한쪽만 팔로우하면 맞팔로우가 아니다")
    fun oneWayFollowIsNotMutual() {
        // Given
        val follower = userRepository.saveTestUser()
        val followee = userRepository.saveTestUser()
        follow(follower, followee)

        // When
        val isMutualFromFollower = userFollowRepository.existsMutualFollow(follower.id!!, followee.id!!)
        val isMutualFromFollowee = userFollowRepository.existsMutualFollow(followee.id!!, follower.id!!)

        // Then
        assertThat(isMutualFromFollower).isFalse()
        assertThat(isMutualFromFollowee).isFalse()
    }

    @Test
    @DisplayName("서로 팔로우하지 않는 두 사용자와 자기 자신은 맞팔로우가 아니다")
    fun unrelatedUsersAndSelfAreNotMutual() {
        // Given
        val firstUser = userRepository.saveTestUser()
        val secondUser = userRepository.saveTestUser()

        // When
        val isMutualBetweenUnrelated = userFollowRepository.existsMutualFollow(firstUser.id!!, secondUser.id!!)
        val isMutualWithSelf = userFollowRepository.existsMutualFollow(firstUser.id!!, firstUser.id!!)

        // Then
        assertThat(isMutualBetweenUnrelated).isFalse()
        assertThat(isMutualWithSelf).isFalse()
    }

    @Test
    @DisplayName("맞팔로우 목록에는 서로 팔로우하는 사용자만 최근에 팔로우한 순서대로 나온다")
    fun mutualFollowListContainsOnlyMutualFollowsInRecentOrder() {
        // Given
        val user = userRepository.saveTestUser()
        val earlierMutual = userRepository.saveTestUser()
        val laterMutual = userRepository.saveTestUser()
        val followingOnly = userRepository.saveTestUser()
        val followerOnly = userRepository.saveTestUser()
        follow(user, earlierMutual)
        follow(earlierMutual, user)
        follow(user, followingOnly)
        follow(followerOnly, user)
        follow(user, laterMutual)
        follow(laterMutual, user)

        // When
        val mutualFollowUserIds = userFollowRepository.findMutualFollowUserIds(user.id!!)

        // Then
        assertThat(mutualFollowUserIds).containsExactly(laterMutual.id, earlierMutual.id)
    }

    private fun follow(
        follower: User,
        following: User,
    ) {
        userFollowRepository.save(UserFollow(follower, following))
    }
}
