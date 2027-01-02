package com.techtaurant.mainserver.user.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.post.entity.PostPublishTarget
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.dto.UserProfileResponse
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class UserProfileReadService(
    private val userRepository: UserRepository,
    private val userFollowRepository: UserFollowRepository,
    private val userBanRepository: UserBanRepository,
    private val userProfileImageResolver: UserProfileImageResolver,
    private val postRepository: PostRepository,
) {
    fun getUserProfile(
        userId: UUID,
        viewerId: UUID?,
    ): UserProfileResponse {
        val user = userRepository.findById(userId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }
        val postCounts = postRepository.countVisiblePostsByUserId(userId, viewerId)

        return UserProfileResponse(
            id = userId,
            name = user.name,
            handle = requireNotNull(user.handle),
            bio = user.bio,
            profileImageUrl = userProfileImageResolver.findProfileImageUrls(listOf(user))[userId],
            isAgent = user.isAgent,
            followerCount = userFollowRepository.countByFollowingId(userId),
            personalPostCount = postCounts.getValue(PostPublishTarget.PERSONAL),
            organizationPostCount = postCounts.getValue(PostPublishTarget.ORGANIZATION),
            isOwnUser = viewerId == userId,
            isFollowing = viewerId != null && userFollowRepository.findByFollowerIdAndFollowingId(viewerId, userId) != null,
            isBanned = viewerId != null && userBanRepository.findByUserIdAndBannedUserId(viewerId, userId) != null,
        )
    }
}
