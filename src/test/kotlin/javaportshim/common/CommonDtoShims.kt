package com.techtaurant.mainserver.common.dto

// Java로 옮긴 타입을 Kotlin 테스트가 예전 생성자 모양 그대로 부를 수 있게 builder로 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun ValidationErrorResponse(errors: Map<String, String>): ValidationErrorResponse = ValidationErrorResponse.builder().errors(errors).build()
