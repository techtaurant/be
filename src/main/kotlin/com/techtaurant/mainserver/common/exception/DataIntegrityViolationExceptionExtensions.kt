package com.techtaurant.mainserver.common.exception

import org.springframework.dao.DataIntegrityViolationException

/**
 * 원인 체인의 메시지에 어긴 제약 이름이 담기므로, 그 메시지에서 [constraintName]을 대소문자 구분 없이 찾는다.
 */
fun DataIntegrityViolationException.isViolationOf(constraintName: String): Boolean =
    generateSequence<Throwable>(this) { current -> current.cause }
        .mapNotNull { throwable -> throwable.message }
        .any { message -> message.contains(constraintName, ignoreCase = true) }
