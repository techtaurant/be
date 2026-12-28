package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.hasKey
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("글의 부제 저장과 응답 통합 테스트")
class PostSubtitleIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("부제를 넣어 글을 발행하면 앞뒤 공백을 뺀 부제가 글 상세와 글 목록에 보인다")
    fun createPost_withSubtitle_returnsSubtitleInDetailAndList() {
        // Given
        val author = userRepository.saveTestUser()

        // When
        val postId = createPost(author, mapOf("subtitle" to "  io_method 하나 바꿨을 뿐인데 읽기가 빨라졌다  "))

        // Then
        assertSubtitleInDetailAndList(author, postId, "io_method 하나 바꿨을 뿐인데 읽기가 빨라졌다")
    }

    @Test
    @DisplayName("조직 글 목록, 사용자 글 목록, 시리즈 상세의 글에도 부제가 보인다")
    fun createPost_organizationPostInSeries_returnsSubtitleInOtherLists() {
        // Given
        val author = userRepository.saveTestUser()
        val organization = organizationRepository.saveTestOrganization()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val postId =
            createPost(author, mapOf("subtitle" to "부제", "organizationId" to organization.id, "newSeriesTitle" to "시리즈"))
        val seriesId = requestGet(author, "/open-api/posts/$postId/series-navigation").extract().path<String>("data[0].id")

        // When & Then
        requestGet(author, "/open-api/organizations/${organization.id}/posts").body("data.content.subtitle", contains("부제"))
        requestGet(author, "/open-api/users/${author.id}/posts").body("data.content.subtitle", contains("부제"))
        requestGet(author, "/open-api/series/$seriesId").body("data.posts.subtitle", contains("부제"))
    }

    @Test
    @DisplayName("부제를 보내지 않고 글을 고치면 부제가 남고, 새 부제를 보내면 앞뒤 공백을 빼고 바뀌며, 빈 부제를 보내면 지워진다")
    fun updatePost_subtitleOmittedOrChangedOrEmpty_keepsOrReplacesOrClearsSubtitle() {
        // Given
        val author = userRepository.saveTestUser()
        val longestSubtitle = "가".repeat(200)
        val postId = createPost(author, mapOf("subtitle" to longestSubtitle))

        // When & Then
        updatePost(author, postId, mapOf("title" to "고친 제목")).statusCode(HttpStatus.OK.value())
        assertSubtitleInDetailAndList(author, postId, longestSubtitle)

        updatePost(author, postId, mapOf("subtitle" to "  고친 부제  ")).statusCode(HttpStatus.OK.value())
        assertSubtitleInDetailAndList(author, postId, "고친 부제")

        updatePost(author, postId, mapOf("subtitle" to "")).statusCode(HttpStatus.OK.value())
        assertSubtitleInDetailAndList(author, postId, null)
    }

    @Test
    @DisplayName("201자 부제는 발행도 수정도 거절하고, 공백만 있는 부제로 발행하면 부제 없는 글이 된다")
    fun createPostAndUpdatePost_tooLongOrBlankSubtitle_rejectsOrSavesNull() {
        // Given
        val author = userRepository.saveTestUser()
        val tooLongSubtitle = "가".repeat(201)

        // When & Then
        assertSubtitleRejected(requestCreatePost(author, mapOf("subtitle" to tooLongSubtitle)))

        val postId = createPost(author, mapOf("subtitle" to "   "))
        assertSubtitleInDetailAndList(author, postId, null)

        assertSubtitleRejected(updatePost(author, postId, mapOf("subtitle" to tooLongSubtitle)))
        assertSubtitleInDetailAndList(author, postId, null)
    }

    @Test
    @DisplayName("부제가 없던 글의 본문만 고치면 성공하고 부제는 계속 null이다")
    fun updatePost_contentOfPostWithoutSubtitle_keepsSubtitleNull() {
        // Given
        val author = userRepository.saveTestUser()
        val postId = createPost(author, emptyMap())

        // When
        updatePost(author, postId, mapOf("content" to "고친 본문")).statusCode(HttpStatus.OK.value())

        // Then
        assertSubtitleInDetailAndList(author, postId, null)
    }

    // 없는 필드를 경로로 읽어도 null이 나오므로, 필드가 있는지까지 hasEntry로 확인한다.
    private fun assertSubtitleInDetailAndList(
        viewer: User,
        postId: UUID,
        expectedSubtitle: String?,
    ) {
        val hasExpectedSubtitle = hasEntry<String, String?>("subtitle", expectedSubtitle)
        assertAll(
            {
                jwtTokenProvider.requestAs(viewer)
                    .`when`()
                    .get("/open-api/posts/{postId}", postId)
                    .then()
                    .statusCode(HttpStatus.OK.value())
                    .body("data", hasExpectedSubtitle)
            },
            {
                jwtTokenProvider.requestAs(viewer)
                    .`when`()
                    .get("/open-api/posts")
                    .then()
                    .statusCode(HttpStatus.OK.value())
                    .body("data.content.size()", equalTo(1))
                    .body("data.content[0].id", equalTo(postId.toString()))
                    .body("data.content[0]", hasExpectedSubtitle)
            },
        )
    }

    private fun assertSubtitleRejected(response: ValidatableResponse) {
        response
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
            .body("data.errors", hasKey("subtitle"))
    }

    private fun requestGet(
        viewer: User,
        path: String,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).get(path).then().statusCode(HttpStatus.OK.value())

    private fun createPost(
        author: User,
        extraFields: Map<String, Any?>,
    ): UUID {
        val createdPostId =
            requestCreatePost(author, extraFields)
                .statusCode(HttpStatus.CREATED.value())
                .extract()
                .path<String>("data.id")
        return UUID.fromString(createdPostId)
    }

    private fun requestCreatePost(
        author: User,
        extraFields: Map<String, Any?>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to "글", "content" to "본문") + extraFields)
            .`when`()
            .post("/api/posts")
            .then()

    private fun updatePost(
        requester: User,
        postId: UUID,
        body: Map<String, Any?>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .patch("/api/posts/{postId}", postId)
            .then()
}
