package com.techtaurant.mainserver.user.dto

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun UpdateUserRequest(
    name: String? = null,
    serviceProfileImageAttachmentId: String? = null,
): UpdateUserRequest =
    UpdateUserRequest.builder()
        .name(name)
        .serviceProfileImageAttachmentId(serviceProfileImageAttachmentId)
        .build()
