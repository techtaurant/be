package com.techtaurant.mainserver.user.application

import org.springframework.dao.DataIntegrityViolationException

internal fun isUserNameUniqueConstraintViolation(exception: DataIntegrityViolationException): Boolean =
    isUniqueConstraintViolation(exception, "uk_users_name")

internal fun isUserHandleUniqueConstraintViolation(exception: DataIntegrityViolationException): Boolean =
    isUniqueConstraintViolation(exception, "uk_users_handle")

private fun isUniqueConstraintViolation(
    exception: DataIntegrityViolationException,
    constraintName: String,
): Boolean {
    return generateSequence<Throwable>(exception) { current -> current.cause }
        .mapNotNull { throwable -> throwable.message }
        .any { message -> message.contains(constraintName, ignoreCase = true) }
}
