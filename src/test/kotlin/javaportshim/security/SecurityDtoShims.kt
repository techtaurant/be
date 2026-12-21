package com.techtaurant.mainserver.security.dto

import com.techtaurant.mainserver.user.enums.UserRole

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun DevTestLoginRequest(
    identifier: String,
    password: String,
    role: UserRole? = null,
): DevTestLoginRequest {
    val builder = DevTestLoginRequest.builder().identifier(identifier).password(password)
    role?.let(builder::role)
    return builder.build()
}
