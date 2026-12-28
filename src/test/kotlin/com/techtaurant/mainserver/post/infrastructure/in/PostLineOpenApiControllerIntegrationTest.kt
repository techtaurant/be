package com.techtaurant.mainserver.post.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("글 원문 줄 id 조회 통합 테스트")
class PostLineOpenApiControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("로그인하지 않아도 공개 글의 줄 목록과 글 상세와 같은 수정 시각을 받는다")
    fun getPostLines_publishedPostWithoutLogin_returnsLines() {
        // Given
        val postId = savePost(userRepository.saveTestUser(), PostStatusEnum.PUBLISHED)
        val postDetailUpdatedAt =
            jwtTokenProvider.requestAs(null)
                .`when`()
                .get("/open-api/posts/{postId}", postId)
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .path<String>("data.updatedAt")

        // When
        val response = getPostLines(postId, null)

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("data.postUpdatedAt", equalTo(postDetailUpdatedAt))
            .body("data.lines.id", contains("a8ea50b2-1", "3d46bae5-1", "6345fb7a-1"))
            .body("data.lines.lineNumber", contains(3, 5, 8))
            .body("data.lines.isCode", contains(false, false, true))
    }

    @Test
    @DisplayName("남의 비공개 글은 로그인 여부와 관계없이 404와 2001을 받는다")
    fun getPostLines_privatePostOfOther_returnsNotFound() {
        // Given
        val stranger = userRepository.saveTestUser()
        val postId = savePost(userRepository.saveTestUser(), PostStatusEnum.PRIVATE)

        // When
        val strangerResponse = getPostLines(postId, stranger)
        val anonymousResponse = getPostLines(postId, null)

        // Then
        assertPostNotFound(strangerResponse)
        assertPostNotFound(anonymousResponse)
    }

    @Test
    @DisplayName("비공개 글의 작성자와 공동 저자는 줄 목록을 받는다")
    fun getPostLines_privatePostByWriters_returnsLines() {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = userRepository.saveTestUser()
        val postId = savePost(author, PostStatusEnum.PRIVATE)
        postCoauthorRepository.saveCoauthors(postId, listOf(coauthor.id!!))

        // When
        val authorResponse = getPostLines(postId, author)
        val coauthorResponse = getPostLines(postId, coauthor)

        // Then
        authorResponse.statusCode(HttpStatus.OK.value()).body("data.lines.lineNumber", contains(3, 5, 8))
        coauthorResponse.statusCode(HttpStatus.OK.value()).body("data.lines.lineNumber", contains(3, 5, 8))
    }

    @Test
    @DisplayName("없는 글은 404와 2001을 받는다")
    fun getPostLines_missingPost_returnsNotFound() {
        // Given
        val missingPostId = UUID.randomUUID()

        // When
        val response = getPostLines(missingPostId, null)

        // Then
        assertPostNotFound(response)
    }

    @Test
    @DisplayName("내가 차단한 사람의 글은 404와 2001을 받는다")
    fun getPostLines_bannedAuthor_returnsNotFound() {
        // Given
        val viewer = userRepository.saveTestUser()
        val bannedAuthor = userRepository.saveTestUser()
        val postId = savePost(bannedAuthor, PostStatusEnum.PUBLISHED)
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedAuthor))

        // When
        val response = getPostLines(postId, viewer)

        // Then
        assertPostNotFound(response)
    }

    @Test
    @DisplayName("API 문서는 줄 목록의 410 응답에 지운 글이라는 오류 예시를 싣는다")
    fun getPostLines_apiDocs_exposesPostDeletedExample() {
        // When
        val apiDocs = jacksonObjectMapper().readTree(RestAssured.get("/v3/api-docs").asString())

        // Then
        val responses = apiDocs.at("/paths/~1open-api~1posts~1{postId}~1lines/get/responses")
        val examples = responses.at("/410/content/application~1json/examples")
        assertThat(examples.map { it.at("/value/status").asInt() }).containsExactly(PostStatus.POST_DELETED.getCustomStatusCode())
    }

    private fun savePost(
        author: User,
        status: PostStatusEnum,
    ): UUID = postRepository.save(Post(title = "글", content = CONTENT, author = author, status = status)).id!!

    private fun getPostLines(
        postId: UUID,
        user: User?,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(user)
            .`when`()
            .get("/open-api/posts/{postId}/lines", postId)
            .then()

    private fun assertPostNotFound(response: ValidatableResponse) {
        response
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(PostStatus.POST_NOT_FOUND.getCustomStatusCode()))
    }

    companion object {
        private val CONTENT =
            """
            ## 측정

            비동기 I/O를 켜면 읽기가 빨라진다.

            - 워커 수는 코어 수와 같게 둔다.

            ~~~ini
            io_method = io_uring
            ~~~
            """.trimIndent()
    }
}
