package com.techtaurant.mainserver.user.entity

import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.enums.UserRole
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun User(
    name: String,
    email: String,
    provider: OAuthProvider,
    identifier: String,
    role: UserRole,
    profileImageUrl: String,
    serviceProfileImageAttachmentId: UUID? = null,
): User =
    User.builder()
        .name(name)
        .email(email)
        .provider(provider)
        .identifier(identifier)
        .role(role)
        .profileImageUrl(profileImageUrl)
        .serviceProfileImageAttachmentId(serviceProfileImageAttachmentId)
        .build()

fun UserBan(
    user: User,
    bannedUser: User,
): UserBan = UserBan.builder().user(user).bannedUser(bannedUser).build()

fun UserFollow(
    follower: User,
    following: User,
): UserFollow = UserFollow.builder().follower(follower).following(following).build()
