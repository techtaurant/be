package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Component
import java.util.UUID

@Component
internal class UserNotificationTargetLoadStrategy(
    private val userRepository: UserRepository,
) : NotificationTargetLoadStrategy<User> {
    override val key: NotificationTargetKey<User> = NotificationTargetKeys.USER

    override val targetNotFoundStatus: StatusIfs = UserStatus.ID_NOT_FOUND

    override fun load(targetIds: Collection<UUID>): Map<UUID, User> {
        if (targetIds.isEmpty()) {
            return emptyMap()
        }

        return userRepository.findAllById(targetIds.distinct()).associateBy { it.id!! }
    }
}
