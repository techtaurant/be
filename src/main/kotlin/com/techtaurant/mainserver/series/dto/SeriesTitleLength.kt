package com.techtaurant.mainserver.series.dto

import com.techtaurant.mainserver.series.entity.Series
import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import kotlin.reflect.KClass

// `@Size`는 앞뒤 공백까지 세므로 공백을 뺀 길이를 재는 제약을 따로 둔다.
@Target(AnnotationTarget.FIELD)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [SeriesTitleLengthValidator::class])
annotation class SeriesTitleLength(
    val message: String = "시리즈 이름은 앞뒤 공백을 뺀 1자 이상 40자 이하여야 합니다",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = [],
)

class SeriesTitleLengthValidator : ConstraintValidator<SeriesTitleLength, String?> {
    override fun isValid(
        title: String?,
        context: ConstraintValidatorContext,
    ): Boolean {
        if (title == null) {
            return true
        }

        val trimmedTitle = title.trim()
        return trimmedTitle.codePointCount(0, trimmedTitle.length) in 1..Series.MAX_TITLE_LENGTH
    }
}
