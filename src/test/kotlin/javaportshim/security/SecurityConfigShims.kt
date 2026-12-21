package com.techtaurant.mainserver.security.config

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun CookieProperties(
    secure: Boolean? = null,
    httpOnly: Boolean? = null,
    sameSite: String? = null,
    path: String? = null,
): CookieProperties {
    val builder = CookieProperties.builder()
    secure?.let(builder::secure)
    httpOnly?.let(builder::httpOnly)
    sameSite?.let(builder::sameSite)
    path?.let(builder::path)
    return builder.build()
}

fun CorsProperties(allowedOriginPatterns: String? = null): CorsProperties {
    val builder = CorsProperties.builder()
    allowedOriginPatterns?.let(builder::allowedOriginPatterns)
    return builder.build()
}
