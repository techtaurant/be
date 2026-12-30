package com.techtaurant.mainserver.organization

import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.specification.RequestSpecification
import java.util.UUID

// 조직 테스트마다 같은 사용자 저장 코드를 복사하지 않으려고 한 곳에 둔다.
fun UserRepository.saveTestUser(
    name: String = "사용자-${UUID.randomUUID()}",
    handle: String? = null,
    profileImageUrl: String = "https://example.com/profile.jpg",
): User =
    save(
        User(
            name = name,
            email = "user-${UUID.randomUUID()}@example.com",
            provider = OAuthProvider.GOOGLE,
            identifier = "user-id-${UUID.randomUUID()}",
            role = UserRole.USER,
            profileImageUrl = profileImageUrl,
            handle = handle,
        ),
    )

fun userSummaryBodyOf(user: User): Map<String, Any?> =
    mapOf(
        "id" to user.id.toString(),
        "name" to user.name,
        "handle" to user.handle,
        "profileImageUrl" to user.profileImageUrl,
        "isAgent" to (user.role == UserRole.AGENT),
    )

fun JwtTokenProvider.accessTokenOf(user: User): String = createAccessToken(requireNotNull(user.id), user.role)

fun JwtTokenProvider.requestAs(user: User?): RequestSpecification =
    given().apply { user?.let { cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessTokenOf(it)) } }
