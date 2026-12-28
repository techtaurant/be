package com.techtaurant.mainserver.organization.dto

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import kotlin.reflect.KClass

/**
 * 앞뒤 공백을 뺀 조직 이름이 2자 이상 30자 이하인지 검사한다.
 * `@Size`는 공백을 빼기 전 길이를 UTF-16 단위로 재서 이름 규칙과 DB 컬럼(문자 수) 길이에 맞지 않아 별도 제약으로 둔다.
 */
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [OrganizationNameLengthValidator::class])
annotation class OrganizationNameLength(
    val message: String = "조직 이름은 앞뒤 공백을 뺀 2자 이상 30자 이하여야 합니다",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class OrganizationNameLengthValidator : ConstraintValidator<OrganizationNameLength, String?> {
    override fun isValid(
        name: String?,
        context: ConstraintValidatorContext,
    ): Boolean {
        // 수정 요청은 이름을 생략할 수 있으므로 null은 통과시킨다.
        if (name == null) {
            return true
        }

        val trimmedName = normalizeOrganizationName(name)
        return trimmedName.codePointCount(0, trimmedName.length) in MIN_NAME_LENGTH..MAX_NAME_LENGTH
    }

    private companion object {
        const val MIN_NAME_LENGTH = 2
        const val MAX_NAME_LENGTH = 30
    }
}
