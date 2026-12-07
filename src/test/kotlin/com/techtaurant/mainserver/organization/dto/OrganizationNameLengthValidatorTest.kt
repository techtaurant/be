package com.techtaurant.mainserver.organization.dto

import jakarta.validation.Validation
import jakarta.validation.Validator
import jakarta.validation.ValidatorFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

@DisplayName("OrganizationNameLength 이름 규칙")
class OrganizationNameLengthValidatorTest {
    private fun nameViolationMessages(name: String): List<String> =
        validator.validate(CreateOrganizationRequest(name = name))
            .filter { it.propertyPath.toString() == "name" }
            .map { it.message }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidNames")
    @DisplayName("공백을 뺀 이름이 2자 미만이거나 30자를 넘으면 위반이 발생한다")
    fun name_outOfLengthRange_hasViolation(
        caseName: String,
        invalidName: String,
    ) {
        // given & when
        val violations = nameViolationMessages(invalidName)

        // then
        assertThat(violations).isNotEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validNames")
    @DisplayName("공백을 뺀 이름이 2자 이상 30자 이하면 위반이 없다")
    fun name_withinLengthRange_hasNoViolation(
        caseName: String,
        validName: String,
    ) {
        // given & when
        val violations = nameViolationMessages(validName)

        // then
        assertThat(violations).isEmpty()
    }

    companion object {
        private const val EMOJI = "\uD83D\uDE00"

        private lateinit var validatorFactory: ValidatorFactory
        private lateinit var validator: Validator

        @BeforeAll
        @JvmStatic
        fun setUpValidator() {
            validatorFactory = Validation.buildDefaultValidatorFactory()
            validator = validatorFactory.validator
        }

        @AfterAll
        @JvmStatic
        fun tearDownValidator() {
            validatorFactory.close()
        }

        @JvmStatic
        fun invalidNames(): Stream<Arguments> =
            Stream.of(
                Arguments.of("빈 문자열", ""),
                Arguments.of("공백뿐", "   "),
                Arguments.of("1자", "가"),
                Arguments.of("앞뒤 공백을 빼면 1자", "  가  "),
                Arguments.of("앞뒤 전각 공백을 빼면 1자", "\u3000가\u3000"),
                Arguments.of("trim이 지우는 제어 문자를 빼면 1자", "\u001F가"),
                Arguments.of("31자", "가".repeat(31)),
                Arguments.of("trim이 지우지 않는 문자를 더한 31자", "\u0085" + "가".repeat(30)),
                Arguments.of("이모지 31개", EMOJI.repeat(31)),
            )

        @JvmStatic
        fun validNames(): Stream<Arguments> =
            Stream.of(
                Arguments.of("2자", "가나"),
                Arguments.of("앞뒤 전각 공백을 뺀 2자", "\u3000다라\u3000"),
                Arguments.of("30자", "가".repeat(30)),
                Arguments.of("이모지 30개", EMOJI.repeat(30)),
            )
    }
}
