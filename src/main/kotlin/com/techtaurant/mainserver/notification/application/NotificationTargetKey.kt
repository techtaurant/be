package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.comment.entity.Comment
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.user.entity.User

// 알림 대상 종류와 그 대상을 조회했을 때 얻는 엔티티 타입을 함께 묶는다.
// 서로 다른 엔티티를 한 저장소에 담아도 꺼낼 때 키가 타입을 정해 주므로, 렌더 전략은 캐스팅 없이 대상을 받는다.
class NotificationTargetKey<T : Any> internal constructor(
    val targetType: NotificationTargetType,
) {
    override fun toString(): String = targetType.name
}

object NotificationTargetKeys {
    val USER = NotificationTargetKey<User>(NotificationTargetType.USER)
    val POST = NotificationTargetKey<Post>(NotificationTargetType.POST)
    val COMMENT = NotificationTargetKey<Comment>(NotificationTargetType.COMMENT)
    val ORGANIZATION = NotificationTargetKey<Organization>(NotificationTargetType.ORGANIZATION)
}
