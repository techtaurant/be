package com.techtaurant.mainserver.user.application

import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.dao.DataIntegrityViolationException
import java.util.stream.Stream

class UserUniqueNameServiceTest {
    private val userRepository: UserRepository = mockk()
    private lateinit var userUniqueNameService: UserUniqueNameService

    @BeforeEach
    fun setUp() {
        userUniqueNameService = UserUniqueNameService(userRepository)
    }

    @Test
    @DisplayName("가입할 때 이름이 계속 겹치면 다섯 번째 저장 오류를 그대로 전달한다")
    fun saveNewUser_repeatedNameConflicts_rethrowsFifthFailure() {
        // Given
        val failures = mutableListOf<DataIntegrityViolationException>()
        every { userRepository.save(any()) } answers {
            val cause = IllegalStateException("duplicate key violates unique constraint UK_USERS_NAME")
            throw DataIntegrityViolationException("insert failed", cause).also { failures += it }
        }

        // When
        val error = assertThrows<DataIntegrityViolationException> { userUniqueNameService.saveNewUser(newUser("중복이름")) }

        // Then
        assertEquals(5, failures.size)
        assertSame(failures.last(), error)
    }

    @Test
    @DisplayName("가입할 때 아이디가 겹치면 이름을 바꿔 재시도하지 않고 원래 오류를 전달한다")
    fun saveNewUser_duplicateHandle_preservesNameAndRethrows() {
        // Given
        val user = newUser("원래이름")
        val failure = DataIntegrityViolationException("duplicate key violates unique constraint uk_users_handle")
        every { userRepository.save(any()) } throws failure andThen user

        // When
        val error = assertThrows<DataIntegrityViolationException> { userUniqueNameService.saveNewUser(user) }

        // Then
        assertSame(failure, error)
        assertEquals("원래이름", user.name)
    }

    @Test
    @DisplayName("닉네임이 유니크하면 원래 이름으로 바로 저장한다")
    fun `save with original name when user name is unique`() {
        val attemptedNames = mutableListOf<String>()

        every { userRepository.save(any()) } answers {
            val user = firstArg<User>()
            attemptedNames += user.name
            user
        }

        val savedUser =
            userUniqueNameService.saveNewUser(
                User(
                    name = "unique-name",
                    email = "unique@test.com",
                    provider = OAuthProvider.GOOGLE,
                    identifier = "google-identifier",
                    role = UserRole.USER,
                    profileImageUrl = "",
                ),
            )

        assertEquals(listOf("unique-name"), attemptedNames)
        assertEquals("unique-name", savedUser.name)
    }

    @Test
    @DisplayName("닉네임 유니크 제약 충돌 시 랜덤 닉네임으로 재시도한다")
    fun `retry with random name when duplicate user name occurs`() {
        val attemptedNames = mutableListOf<String>()

        every { userRepository.save(any()) } answers {
            val user = firstArg<User>()
            attemptedNames += user.name

            if (attemptedNames.size == 1) {
                throw DataIntegrityViolationException("duplicate key value violates unique constraint \"uk_users_name\"")
            }

            user
        }

        val savedUser =
            userUniqueNameService.saveNewUser(
                User(
                    name = "duplicate-name",
                    email = "duplicate@test.com",
                    provider = OAuthProvider.GOOGLE,
                    identifier = "google-identifier",
                    role = UserRole.USER,
                    profileImageUrl = "",
                ),
            )

        assertEquals(2, attemptedNames.size)
        assertEquals("duplicate-name", attemptedNames.first())
        assertNotEquals("duplicate-name", attemptedNames.last())
        assertEquals(12, attemptedNames.last().length)
        assertEquals(attemptedNames.last(), savedUser.name)
    }

    @Test
    @DisplayName("다른 유니크 제약 충돌은 재시도하지 않고 그대로 예외를 던진다")
    fun `rethrow when other unique constraint occurs`() {
        every { userRepository.save(any()) } throws
            DataIntegrityViolationException("duplicate key value violates unique constraint \"users_identifier_provider_key\"")

        val exception =
            assertThrows<DataIntegrityViolationException> {
                userUniqueNameService.saveNewUser(
                    User(
                        name = "duplicate-name",
                        email = "duplicate@test.com",
                        provider = OAuthProvider.GOOGLE,
                        identifier = "google-identifier",
                        role = UserRole.USER,
                        profileImageUrl = "",
                    ),
                )
            }

        assertTrue(exception.message!!.contains("users_identifier_provider_key"))
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("longProviderNames")
    @DisplayName("처음 로그인한 사람의 이름은 앞뒤 공백을 뺀 앞 30자로 저장하고, 이모지를 쪼개거나 끝에 공백을 남기지 않는다")
    fun `save first thirty characters when provider name is long`(
        description: String,
        providerName: String,
        expectedName: String,
    ) {
        // Given
        val attemptedNames = recordAttemptedNames()

        // When
        val savedUser = userUniqueNameService.saveNewUser(newUser(providerName))

        // Then
        assertEquals(expectedName, savedUser.name)
        assertEquals(listOf(expectedName), attemptedNames)
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "   "])
    @DisplayName("처음 로그인한 사람의 이름이 비었거나 공백뿐이면 임의의 12자 이름으로 저장한다")
    fun `save random name when provider name is blank`(blankName: String) {
        // Given
        val attemptedNames = recordAttemptedNames()

        // When
        val savedUser = userUniqueNameService.saveNewUser(newUser(blankName))

        // Then
        assertTrue(savedUser.name.matches(Regex("[a-z0-9]{12}")), "저장된 이름: '${savedUser.name}'")
        assertEquals(listOf(savedUser.name), attemptedNames)
    }

    private fun recordAttemptedNames(): List<String> {
        val attemptedNames = mutableListOf<String>()
        every { userRepository.save(any()) } answers { firstArg<User>().also { attemptedNames += it.name } }
        return attemptedNames
    }

    private fun newUser(name: String): User =
        User(
            name = name,
            email = "new-user@test.com",
            provider = OAuthProvider.GOOGLE,
            identifier = "google-identifier",
            role = UserRole.USER,
            profileImageUrl = "",
        )

    companion object {
        @JvmStatic
        fun longProviderNames(): Stream<Arguments> =
            Stream.of(
                Arguments.of("45자", "가".repeat(30) + "나".repeat(15), "가".repeat(30)),
                Arguments.of("앞뒤에 공백이 붙은 30자", "  ${"가".repeat(30)} ", "가".repeat(30)),
                Arguments.of("한글 뒤에 이모지 44개", "가" + "😀".repeat(44), "가" + "😀".repeat(29)),
                Arguments.of("30번째 글자가 공백인 45자", "가".repeat(29) + " " + "나".repeat(15), "가".repeat(29)),
            )
    }
}
