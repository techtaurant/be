package com.techtaurant.mainserver.user.application

import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class UserSummaryReadService(
    private val userRepository: UserRepository,
    private val userProfileImageResolver: UserProfileImageResolver,
) {
    fun getUserSummaries(userIds: Collection<UUID>): Map<UUID, UserSummaryResponse> {
        val users = userRepository.findAllById(userIds.distinct())
        val profileImageUrlByUserId = userProfileImageResolver.findProfileImageUrls(users)

        return users.associate { user ->
            val userId = user.id!!
            userId to
                UserSummaryResponse(
                    id = userId,
                    name = user.name,
                    handle = requireNotNull(user.handle),
                    profileImageUrl = profileImageUrlByUserId[userId],
                    isAgent = user.role == UserRole.AGENT,
                )
        }
    }
}
