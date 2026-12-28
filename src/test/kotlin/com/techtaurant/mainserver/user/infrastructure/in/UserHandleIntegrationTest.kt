package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.comment.entity.Comment
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.matchesPattern
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate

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
    @DisplayName("이미 있는 사용자는 이름으로 아이디를 받고, 이름을 쓸 수 없거나 늦게 가입했으면 임의 아이디를 받는다")
    fun fillHandles_existingUsers_givesNameToEarliestUserAndGeneratedHandleToOthers() {
        // Given
        val fillUsersHandleSql = readFillUsersHandleSql()
        val laterUser = saveUserNamed("hana")
        val earliestUser = saveUserNamed("Hana")
        val koreanNameUser = saveUserNamed("김하나")
        val reservedNameUser = saveUserNamed("admin")
        jdbcTemplate.update("UPDATE users SET created_at_utc = created_at_utc - INTERVAL '1 day' WHERE id = ?", earliestUser.id)
        jdbcTemplate.update("UPDATE users SET handle = NULL")

        // When
        jdbcTemplate.execute(fillUsersHandleSql)

        // Then
        val otherHandles = listOf(laterUser, koreanNameUser, reservedNameUser).map { findUser(it).handle }
        assertAll(
            { assertThat(findUser(earliestUser).handle).isEqualTo("hana") },
            { assertThat(otherHandles).doesNotHaveDuplicates().allSatisfy { assertThat(it).matches(GENERATED_HANDLE_PATTERN) } },
        )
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

    private fun saveUserNamed(name: String): User = userRepository.save(userRepository.saveTestUser().also { it.name = name })

    private fun updateHandleBySql(
        user: User,
        handle: String,
    ) {
        jdbcTemplate.update("UPDATE users SET handle = ? WHERE id = ?", handle, user.id)
    }

    private fun readFillUsersHandleSql(): String {
        val migrations = PathMatchingResourcePatternResolver().getResources("classpath:db/migration/V*__fill_users_handle.sql")
        assertThat(migrations).describedAs("기존 사용자의 아이디를 채우는 마이그레이션").hasSize(1)
        return migrations.single().getContentAsString(Charsets.UTF_8)
    }

    companion object {
        private const val GENERATED_HANDLE_PATTERN = "user-[0-9a-f]{12}"
    }
}
