package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasKey
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus

@DisplayName("태그 목록과 임시저장 목록의 커서와 크기 검사 통합 테스트")
class TagAndDraftListPagingIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    private lateinit var author: User

    @BeforeEach
    fun setUpTagAndDraft() {
        author = userRepository.saveTestUser()
        val tag = tagRepository.save(Tag(name = "spring"))
        postRepository.save(Post(title = "발행한 글", content = "본문", author = author, tags = mutableSetOf(tag)))
        postRepository.save(Post(title = "임시저장", content = "본문", author = author, status = PostStatusEnum.DRAFT))
    }

    @ParameterizedTest
    @ValueSource(strings = ["abc", "abc_01234567-89ab-cdef-0123-456789abcdef", "1_abc"])
    @DisplayName("태그 목록에 읽을 수 없는 커서를 보내면 200과 빈 페이지를 돌려준다")
    fun getTags_unreadableCursor_returnsEmptyPage(cursor: String) {
        // When
        val response = given().queryParam("cursor", cursor).get("/open-api/tags").then()

        // Then
        response.isEmptyPage()
    }

    @ParameterizedTest
    @ValueSource(strings = ["abc", "abc_01234567-89ab-cdef-0123-456789abcdef", "1_abc"])
    @DisplayName("임시저장 목록에 읽을 수 없는 커서를 보내면 200과 빈 페이지를 돌려준다")
    fun getMyDrafts_unreadableCursor_returnsEmptyPage(cursor: String) {
        // When
        val response = jwtTokenProvider.requestAs(author).queryParam("cursor", cursor).get("/api/posts/drafts").then()

        // Then
        response.isEmptyPage()
    }

    @ParameterizedTest
    @ValueSource(ints = [-5, 0, 101])
    @DisplayName("태그 목록의 size가 1~100을 벗어나면 400과 그 값의 이름을 돌려준다")
    fun getTags_sizeOutOfRange_returnsBadRequestWithParameterName(size: Int) {
        // When
        val response = given().queryParam("size", size).get("/open-api/tags").then()

        // Then
        response.isBadRequestFor("getTags.size")
    }

    @ParameterizedTest
    @ValueSource(ints = [-5, 0, 101])
    @DisplayName("임시저장 목록의 size가 1~100을 벗어나면 400과 그 값의 이름을 돌려준다")
    fun getMyDrafts_sizeOutOfRange_returnsBadRequestWithParameterName(size: Int) {
        // When
        val response = jwtTokenProvider.requestAs(author).queryParam("size", size).get("/api/posts/drafts").then()

        // Then
        response.isBadRequestFor("getMyDrafts.size")
    }

    @Test
    @DisplayName("태그 목록의 nextCursor를 보내면 다음 태그를 읽고 마지막 페이지에서 끝난다")
    fun getTags_nextCursor_returnsNextPage() {
        // Given
        val tag = tagRepository.save(Tag(name = "kotlin"))
        repeat(2) {
            postRepository.save(Post(title = "코틀린 글 $it", content = "본문", author = author, tags = mutableSetOf(tag)))
        }

        // When
        val firstPage = given().queryParam("size", 1).get("/open-api/tags").then()
        val nextCursor = firstPage.extract().path<String>("data.nextCursor")
        val secondPage = given().queryParam("size", 1).queryParam("cursor", nextCursor).get("/open-api/tags").then()

        // Then
        firstPage.body("data.content.name", contains("kotlin"))
        secondPage
            .body("data.content.name", contains("spring"))
            .isLastPage()
    }

    @Test
    @DisplayName("임시저장 목록의 nextCursor를 보내면 다음 임시저장을 읽고 마지막 페이지에서 끝난다")
    fun getMyDrafts_nextCursor_returnsNextPage() {
        // Given
        postRepository.save(Post(title = "나중 임시저장", content = "본문", author = author, status = PostStatusEnum.DRAFT))

        // When
        val firstPage = jwtTokenProvider.requestAs(author).queryParam("size", 1).get("/api/posts/drafts").then()
        val nextCursor = firstPage.extract().path<String>("data.nextCursor")
        val secondPage =
            jwtTokenProvider.requestAs(author)
                .queryParam("size", 1)
                .queryParam("cursor", nextCursor)
                .get("/api/posts/drafts")
                .then()

        // Then
        firstPage.body("data.content.title", contains("나중 임시저장"))
        secondPage
            .body("data.content.title", contains("임시저장"))
            .isLastPage()
    }

    private fun ValidatableResponse.isLastPage(): ValidatableResponse =
        statusCode(HttpStatus.OK.value())
            .body("data.nextCursor", nullValue())
            .body("data.hasNext", equalTo(false))

    private fun ValidatableResponse.isEmptyPage(): ValidatableResponse =
        statusCode(HttpStatus.OK.value())
            .body("data.content", empty<Any>())
            .body("data.nextCursor", nullValue())
            .body("data.hasNext", equalTo(false))
            .body("data.size", equalTo(0))

    private fun ValidatableResponse.isBadRequestFor(valueName: String): ValidatableResponse =
        statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(HttpStatus.BAD_REQUEST.value()))
            .body("data.errors", hasKey(valueName))
}
