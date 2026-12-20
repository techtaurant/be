package com.techtaurant.mainserver.security.jwt

import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun JwtClaims(
    userId: UUID,
    role: String,
    isPermanent: Boolean,
): JwtClaims = JwtClaims.builder().userId(userId).role(role).isPermanent(isPermanent).build()

fun JwtProperties(
    secret: String,
    accessTokenExpireMs: Long? = null,
    refreshTokenExpireMs: Long? = null,
): JwtProperties {
    val builder = JwtProperties.builder().secret(secret)
    accessTokenExpireMs?.let(builder::accessTokenExpireMs)
    refreshTokenExpireMs?.let(builder::refreshTokenExpireMs)
    return builder.build()
}
