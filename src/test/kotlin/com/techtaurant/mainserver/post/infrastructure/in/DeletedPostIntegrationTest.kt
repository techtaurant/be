package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.http.Method
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("지운 글과 없는 글을 구분하는 응답 통합 테스트")
class DeletedPostIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    private lateinit var author: User

    @BeforeEach
    fun saveAuthor() {
        author = userRepository.saveTestUser()
    }

    @Test
    @DisplayName("공개된 채로 지운 글의 주소를 열면 지운 글이라는 410을 받는다")
    fun getPostDetail_deletedPublishedPost_returnsGone() {
        // Given
        val postId = saveAndDeletePost(PostStatusEnum.PUBLISHED)

        // When
        val response = request(Method.GET, POST_DETAIL_PATH, postId, viewer = null)

        // Then
        assertThat(errorOf(response)).isEqualTo(POST_DELETED)
    }

    @Test
    @DisplayName("지운 글의 줄 목록, 시리즈 이동 정보, 조회 기록, 내 글 상세, 임시 저장 글 읽기도 모두 410을 받는다")
    fun postReadApis_deletedPublishedPost_returnGone() {
        // Given
        val postId = saveAndDeletePost(PostStatusEnum.PUBLISHED)

        // When
        val errors =
            listOf(
                Method.GET to "/open-api/posts/{postId}/lines",
                Method.GET to "/open-api/posts/{postId}/series-navigation",
                Method.POST to "/open-api/posts/{postId}/view-logs",
                Method.GET to "/api/users/me/posts/{postId}",
                Method.GET to "/api/posts/drafts/{postId}",
            ).associate { (method, path) -> path to errorOf(request(method, path, postId, viewer = author)) }

        // Then
        assertThat(errors).allSatisfy { _, error -> assertThat(error).isEqualTo(POST_DELETED) }
    }

    @Test
    @DisplayName("비공개 글과 임시 저장 글, 공개했다가 비공개로 바꾼 글은 지운 뒤에 지운 사람이 열어도 남이 열어도 없는 글이라는 404를 받는다")
    fun getPostDetail_deletedUnpublishedPost_returnsNotFound() {
        // Given
        val otherUser = userRepository.saveTestUser()
        val postIds =
            listOf(PostStatusEnum.PRIVATE, PostStatusEnum.DRAFT).map(::saveAndDeletePost) +
                savePost(PostStatusEnum.PUBLISHED).also(::makePrivate).also(::deletePost)

        // When
        val errors =
            postIds.flatMap { postId ->
                listOf(author, otherUser).map { viewer -> errorOf(request(Method.GET, POST_DETAIL_PATH, postId, viewer)) }
            }

        // Then
        assertThat(errors).hasSize(6).containsOnly(POST_NOT_FOUND)
    }

    @Test
    @DisplayName("처음부터 없는 글을 열거나 이미 지운 글을 다시 지우면 404를 받는다")
    fun getOrDeletePost_missingPost_returnsNotFound() {
        // Given
        val deletedPostId = saveAndDeletePost(PostStatusEnum.PUBLISHED)

        // When
        val missingPostResponse = request(Method.GET, POST_DETAIL_PATH, UUID.randomUUID(), viewer = null)
        val repeatedDeleteResponse = request(Method.DELETE, DELETE_POST_PATH, deletedPostId, viewer = author)

        // Then
        assertThat(errorOf(missingPostResponse)).isEqualTo(POST_NOT_FOUND)
        assertThat(errorOf(repeatedDeleteResponse)).isEqualTo(POST_NOT_FOUND)
    }

    private fun saveAndDeletePost(status: PostStatusEnum): UUID = savePost(status).also(::deletePost)

    private fun savePost(status: PostStatusEnum): UUID =
        postRepository.save(Post(title = "글", content = "본문", author = author, status = status)).id!!

    private fun makePrivate(postId: UUID) {
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .body(mapOf("status" to PostStatusEnum.PRIVATE))
            .patch("/api/posts/{postId}", postId)
            .then()
            .statusCode(HttpStatus.OK.value())
    }

    private fun deletePost(postId: UUID) {
        request(Method.DELETE, DELETE_POST_PATH, postId, viewer = author).then().statusCode(HttpStatus.NO_CONTENT.value())
    }

    private fun request(
        method: Method,
        path: String,
        postId: UUID,
        viewer: User?,
    ): Response = jwtTokenProvider.requestAs(viewer).request(method, path, postId)

    private fun errorOf(response: Response): Pair<Int, Int> = response.statusCode to response.path("status")

    companion object {
        private const val POST_DETAIL_PATH = "/open-api/posts/{postId}"
        private const val DELETE_POST_PATH = "/api/posts/{postId}"
        private val POST_DELETED = HttpStatus.GONE.value() to 2020
        private val POST_NOT_FOUND = HttpStatus.NOT_FOUND.value() to 2001
    }
}
