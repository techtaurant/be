package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.comment.entity.Comment
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.dto.UpdateUserRequest
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.matchesPattern
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("사용자 아이디와 소개 통합 테스트")
class UserHandleIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var commentRepository: CommentRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Test
    @DisplayName("아이디를 정하지 않고 가입한 사용자는 user-로 시작하는 임의 아이디를 받는다")
    fun saveUser_withoutHandle_receivesGeneratedHandle() {
        // When
        val savedUser = userRepository.saveTestUser()

        // Then
        assertThat(savedUser.handle).matches(GENERATED_HANDLE_PATTERN)
        assertThat(findUser(savedUser).handle).isEqualTo(savedUser.handle)
    }

    @Test
    @DisplayName("이름만 고쳐 저장하면 아이디와 소개는 그대로다")
    fun saveUser_nameChanged_keepsHandleAndBio() {
        // Given
        val user =
            userRepository.saveTestUser().apply {
                handle = "hana.dev"
                bio = "백엔드 개발자입니다"
            }
        userRepository.save(user)

        // When
        userRepository.save(findUser(user).apply { name = "새이름" })

        // Then
        val renamedUser = findUser(user)
        assertAll(
            { assertThat(renamedUser.name).isEqualTo("새이름") },
            { assertThat(renamedUser.handle).isEqualTo("hana.dev") },
            { assertThat(renamedUser.bio).isEqualTo("백엔드 개발자입니다") },
        )
    }

    @ParameterizedTest
    @ValueSource(strings = ["Hana", "하나", "ab", "hana."])
    @DisplayName("형식에 맞지 않는 아이디는 저장되지 않는다")
    fun updateHandle_invalidFormat_violatesFormatConstraint(invalidHandle: String) {
        // Given
        val user = userRepository.saveTestUser()

        // When & Then
        assertThatThrownBy { updateHandleBySql(user, invalidHandle) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("ck_users_handle_format")
    }

    @Test
    @DisplayName("30자를 넘는 아이디는 저장되지 않는다")
    fun updateHandle_longerThanThirtyCharacters_exceedsColumnLength() {
        // Given
        val user = userRepository.saveTestUser()

        // When & Then
        assertThatThrownBy { updateHandleBySql(user, "a".repeat(31)) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("character varying(30)")
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "ab", "abc", "a.b", "a_b", "a-b", "a+b", "a..b", "1ab", ".ab", "_ab", "-ab", "ab1", "ab.", "ab_", "ab-",
            "abcdefghijklmnopqrstuvwxyz0123", "abcdefghijklmnopqrstuvwxyz012_", "abcdefghijklmnopqrstuvwxyz012-",
            "abcdefghijklmnopqrstuvwxyz012.", "abcdefghijklmnopqrstuvwxyz01234",
        ],
    )
    @DisplayName("내 정보 수정 API는 DB가 받는 형식의 아이디만 받는다")
    fun updateMe_handleAtFormatBoundary_acceptsOnlyWhatDatabaseAccepts(handle: String) {
        // Given
        val user = userRepository.saveTestUser()

        // When
        val responseStatusCode =
            jwtTokenProvider.requestAs(user)
                .contentType("application/json")
                .body(UpdateUserRequest(handle = handle))
                .patch("/api/users/me")
                .statusCode()

        // Then
        val expectedStatus = if (isAcceptedByDatabase(user, handle)) HttpStatus.OK else HttpStatus.BAD_REQUEST
        assertThat(responseStatusCode).isEqualTo(expectedStatus.value())
    }

    @Test
    @DisplayName("다른 사람이 쓰는 아이디는 저장되지 않는다")
    fun saveUser_handleTakenByAnotherUser_violatesUniqueIndex() {
        // Given
        val firstUser = userRepository.saveTestUser().apply { handle = "hana" }
        val secondUser = userRepository.saveTestUser().apply { handle = "hana" }
        userRepository.save(firstUser)

        // When & Then
        assertThatThrownBy { userRepository.save(secondUser) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("uk_users_handle")
    }

    @Test
    @DisplayName("아이디를 비울 수 없다")
    fun updateHandle_null_violatesNotNullConstraint() {
        // Given
        val user = userRepository.saveTestUser()

        // When & Then
        assertThatThrownBy { updateHandleBySql(user, null) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("null value in column \"handle\"")
    }

    @Test
    @DisplayName("아이디를 모르는 이전 버전 서버가 사용자를 저장해도 임의 아이디를 받는다")
    fun insertUser_columnsOfPreviousVersion_receivesGeneratedHandle() {
        // Given
        val userId = UUID.randomUUID()

        // When
        jdbcTemplate.update(
            """
            INSERT INTO users (
                id, name, email, provider, identifier, role, profile_image_url,
                service_profile_image_attachment_id, created_at_utc, updated_at_utc
            )
            VALUES (?, '김하나', 'hana@example.com', 'GOOGLE', 'google-hana', 'USER', '', NULL, now(), now())
            """.trimIndent(),
            userId,
        )

        // Then
        val savedUser = userRepository.findById(userId).orElseThrow()
        assertThat(savedUser.handle).matches(GENERATED_HANDLE_PATTERN)
    }

    @Test
    @DisplayName("팔로우 목록, 차단 목록, 글, 댓글에서 읽은 사용자에게 모두 아이디가 있다")
    fun readUser_fromFollowsBansPostAndComment_includesHandle() {
        // Given
        val author = userRepository.save(userRepository.saveTestUser().apply { handle = "hana.dev" })
        val reader = userRepository.save(userRepository.saveTestUser().apply { handle = "minji" })
        val readerId = reader.id!!
        userFollowRepository.save(UserFollow(follower = reader, following = author))
        userBanRepository.save(UserBan(user = reader, bannedUser = author))
        val post = postRepository.save(Post(title = "게시물", content = "본문", author = author))
        val commentId = commentRepository.save(Comment(content = "댓글", post = post, author = reader)).id!!

        // When
        val follow = userFollowRepository.findAllByFollowerIdOrderByCreatedAtDesc(readerId).single()
        val ban = userBanRepository.findAllByUserIdOrderByCreatedAtDesc(readerId).single()
        val foundPost = postRepository.findPostDetailById(post.id!!)!!
        val foundComment = commentRepository.findById(commentId).orElseThrow()

        // Then
        assertAll(
            { assertThat(follow.follower.handle).isEqualTo("minji") },
            { assertThat(follow.following.handle).isEqualTo("hana.dev") },
            { assertThat(ban.bannedUser.handle).isEqualTo("hana.dev") },
            { assertThat(foundPost.author.handle).isEqualTo("hana.dev") },
            { assertThat(foundComment.author.handle).isEqualTo("minji") },
        )
    }

    @ParameterizedTest
    @ValueSource(strings = [FOLLOWERS_PATH, FOLLOWINGS_PATH, BANS_PATH])
    @DisplayName("팔로워, 팔로잉, 차단 목록의 줄마다 그 사람의 아이디가 있다")
    fun getUserList_twoUsers_returnsHandleOfEachUser(listPath: String) {
        // Given
        val owner = userRepository.saveTestUser()
        val listedUsers = saveListedUsers(owner, count = 2)

        // When
        val rows = getUserList(listPath, owner).extract().path<List<Map<String, Any?>>>("data")

        // Then
        assertThat(rows.map { it["userId"] to it["handle"] })
            .containsExactlyInAnyOrderElementsOf(listedUsers.map { it.id.toString() to it.handle })
    }

    @ParameterizedTest
    @ValueSource(strings = [FOLLOWERS_PATH, FOLLOWINGS_PATH, BANS_PATH])
    @DisplayName("팔로워, 팔로잉, 차단 목록은 1줄일 때와 20줄일 때 실행하는 SQL 수가 같다")
    fun getUserList_moreUsers_executesSameStatementCount(listPath: String) {
        // Given
        val singleUserOwner = userRepository.saveTestUser().also { saveListedUsers(it, count = 1) }
        val manyUsersOwner = userRepository.saveTestUser().also { saveListedUsers(it, count = 20) }

        // When
        val singleUserStatementCount =
            sqlStatementCounter.countStatements { getUserList(listPath, singleUserOwner).body("data", hasSize<Any>(1)) }
        val manyUsersStatementCount =
            sqlStatementCounter.countStatements { getUserList(listPath, manyUsersOwner).body("data", hasSize<Any>(20)) }

        // Then
        assertThat(manyUsersStatementCount).isPositive().isEqualTo(singleUserStatementCount)
    }

    @Test
    @DisplayName("내 정보를 조회하면 아이디가 있고, 쓰지 않은 소개는 null이다")
    fun getMe_withoutBio_returnsHandleAndNullBio() {
        // Given
        val user = userRepository.saveTestUser()

        // When & Then
        jwtTokenProvider.requestAs(user)
            .get("/api/users/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.handle", matchesPattern(GENERATED_HANDLE_PATTERN))
            .body("data", hasEntry("bio", null))
    }

    private fun findUser(user: User): User = userRepository.findById(user.id!!).orElseThrow()

    private fun saveListedUsers(
        owner: User,
        count: Int,
    ): List<User> =
        List(count) { userRepository.saveTestUser() }.onEach {
            userFollowRepository.save(UserFollow(follower = it, following = owner))
            userFollowRepository.save(UserFollow(follower = owner, following = it))
            userBanRepository.save(UserBan(user = owner, bannedUser = it))
        }

    private fun getUserList(
        listPath: String,
        owner: User,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(owner).get(listPath.replace("{userId}", owner.id.toString())).then().statusCode(HttpStatus.OK.value())

    private fun isAcceptedByDatabase(
        user: User,
        handle: String,
    ): Boolean =
        try {
            updateHandleBySql(user, handle)
            true
        } catch (_: DataIntegrityViolationException) {
            false
        }

    private fun updateHandleBySql(
        user: User,
        handle: String?,
    ) {
        jdbcTemplate.update("UPDATE users SET handle = ? WHERE id = ?", handle, user.id)
    }

    companion object {
        private const val GENERATED_HANDLE_PATTERN = "user-[0-9a-f]{12}"
        private const val FOLLOWERS_PATH = "/open-api/users/{userId}/followers"
        private const val FOLLOWINGS_PATH = "/open-api/users/{userId}/followings"
        private const val BANS_PATH = "/api/users/me/bans"
    }
}
