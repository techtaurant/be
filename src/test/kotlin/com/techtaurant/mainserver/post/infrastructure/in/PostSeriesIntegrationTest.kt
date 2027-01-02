package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.Series.Companion.SERIES
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.nullValue
import org.jooq.DSLContext
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

@DisplayName("글 작성·수정 시 시리즈 담기 통합 테스트")
class PostSeriesIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var seriesRepository: SeriesRepository

    @Autowired
    private lateinit var seriesPostRepository: SeriesPostRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @Test
    @DisplayName("글을 발행하면서 고른 개인 시리즈와 조직 시리즈마다 맨 뒤에 담긴다")
    fun createPost_publishedWithSeries_appendsToEachSeries() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val personalSeriesId = savePersonalSeries(author)
        val otherPersonalSeriesId = savePersonalSeries(author)
        val existingPostId = postRepository.save(Post(title = "기존 글", content = "본문", author = author)).id!!
        seriesPostRepository.appendPost(personalSeriesId, existingPostId)
        val organizationSeriesId = saveOrganizationSeries(organization)

        // When
        val personalPostId = createPost(author, mapOf("seriesIds" to listOf(personalSeriesId, otherPersonalSeriesId)))
        val organizationPostId =
            createPost(author, mapOf("organizationId" to organization.id, "seriesIds" to listOf(organizationSeriesId)))

        // Then
        assertThat(seriesPostRepository.findPostIdsBySeriesId(personalSeriesId)).containsExactly(existingPostId, personalPostId)
        assertThat(seriesPostRepository.findPostIdsBySeriesId(otherPersonalSeriesId)).containsExactly(personalPostId)
        assertThat(seriesPostRepository.findPostIdsBySeriesId(organizationSeriesId)).containsExactly(organizationPostId)
    }

    @Test
    @DisplayName("다른 사람의 시리즈, 다른 주인의 글을 담는 시리즈, 발행하지 않은 글은 거절하고 글을 만들지 않는다")
    fun createPost_notContainableSeries_rejectsWithoutCreatingPost() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val othersSeriesId = savePersonalSeries(userRepository.saveTestUser())
        val organizationSeriesId = saveOrganizationSeries(organization)
        val personalSeriesId = savePersonalSeries(author)

        // When & Then
        requestCreatePost(author, mapOf("seriesIds" to listOf(othersSeriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))
        requestCreatePost(author, mapOf("seriesIds" to listOf(organizationSeriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        requestCreatePost(author, mapOf("status" to PostStatusEnum.DRAFT, "seriesIds" to listOf(personalSeriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        assertThat(dsl.fetchCount(POSTS, POSTS.AUTHOR_ID.eq(author.id))).isZero()
        assertThat(seriesPostRepository.findPostIdsBySeriesId(personalSeriesId)).isEmpty()
    }

    @Test
    @DisplayName("글을 고치면서 시리즈 목록을 보내면 새 시리즈 맨 뒤에 담고 빠진 시리즈에서 빼며, 빈 목록이면 모두 뺀다")
    fun updatePost_seriesIds_addsAndRemovesSeries() {
        // Given
        val author = userRepository.saveTestUser()
        val (keptSeriesId, removedSeriesId, addedSeriesId) = List(3) { savePersonalSeries(author) }
        val existingPostId = postRepository.save(Post(title = "기존 글", content = "본문", author = author)).id!!
        seriesPostRepository.appendPost(addedSeriesId, existingPostId)
        val postId = createPost(author, mapOf("seriesIds" to listOf(keptSeriesId, removedSeriesId)))

        // When
        updatePost(author, postId, mapOf("seriesIds" to listOf(keptSeriesId, addedSeriesId))).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactlyInAnyOrder(keptSeriesId, addedSeriesId)
        assertThat(seriesPostRepository.findPostIdsBySeriesId(addedSeriesId)).containsExactly(existingPostId, postId)

        // 시리즈 목록을 생략하면 그대로 두고, 빈 목록을 보내면 모두 뺀다.
        updatePost(author, postId, mapOf("title" to "고친 제목")).statusCode(HttpStatus.OK.value())
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactlyInAnyOrder(keptSeriesId, addedSeriesId)
        updatePost(author, postId, mapOf("seriesIds" to emptyList<UUID>())).statusCode(HttpStatus.OK.value())
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).isEmpty()
    }

    @Test
    @DisplayName("임시저장 글을 발행하면서 시리즈를 담고, 작성자가 다룰 수 없는 공동 저자의 시리즈는 목록에서 빠져도 그대로 둔다")
    fun updatePost_publishDraftWithSeries_keepsCoauthorSeries() {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = saveMutualFollower(author)
        val authorSeriesId = savePersonalSeries(author)
        val coauthorSeriesId = savePersonalSeries(coauthor)
        val othersSeriesId = savePersonalSeries(userRepository.saveTestUser())
        val postId = createPost(author, mapOf("status" to PostStatusEnum.DRAFT, "coauthorIds" to listOf(coauthor.id)))

        // When & Then
        updatePost(author, postId, mapOf("status" to PostStatusEnum.PUBLISHED, "seriesIds" to listOf(authorSeriesId)))
            .statusCode(HttpStatus.OK.value())
        updatePost(coauthor, postId, mapOf("seriesIds" to listOf(authorSeriesId, coauthorSeriesId)))
            .statusCode(HttpStatus.OK.value())
        updatePost(author, postId, mapOf("seriesIds" to listOf(othersSeriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactlyInAnyOrder(authorSeriesId, coauthorSeriesId)

        updatePost(author, postId, mapOf("seriesIds" to emptyList<UUID>())).statusCode(HttpStatus.OK.value())
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactly(coauthorSeriesId)
    }

    @Test
    @DisplayName("새 시리즈 이름을 넣어 발행하면 앞뒤 공백을 뺀 이름의 개인 시리즈가 생기고 글이 첫 회차로 담긴다")
    fun createPost_newSeriesTitle_createsSeriesWithPostAsFirst() {
        // Given
        val author = userRepository.saveTestUser()
        val longestSeriesTitle = "가".repeat(40)

        // When
        val postId = createPost(author, mapOf("newSeriesTitle" to " $longestSeriesTitle "))

        // Then
        jwtTokenProvider.requestAs(author)
            .`when`()
            .get("/open-api/posts/{postId}/series-navigation", postId)
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.size()", equalTo(1))
            .body("data[0].title", equalTo(longestSeriesTitle))
            .body("data[0].organization", nullValue())
            .body("data[0].creatorId", equalTo(author.id.toString()))
            .body("data[0].position", equalTo(1))
            .body("data[0].total", equalTo(1))
        assertThat(dsl.fetchCount(SERIES)).isEqualTo(1)
    }

    @Test
    @DisplayName("조직 글을 새 시리즈 이름과 함께 발행하면 그 조직의 시리즈가 생기고 글이 담긴다")
    fun createPost_organizationPostWithNewSeriesTitle_createsOrganizationSeries() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)

        // When
        val postId = createPost(author, mapOf("organizationId" to organization.id, "newSeriesTitle" to "새 시리즈"))

        // Then
        val organizationSeries = seriesRepository.findAllByOrganizationId(organization.id!!)
        assertThat(organizationSeries.map { it.title }).containsExactly("새 시리즈")
        assertThat(seriesPostRepository.findPostIdsBySeriesId(organizationSeries.single().id!!)).containsExactly(postId)
        assertThat(seriesRepository.findPersonalByCreatorId(author.id!!)).isEmpty()
    }

    @Test
    @DisplayName("공동 저자가 개인 글을 고치면서 새 시리즈를 만들면 공동 저자의 시리즈가 생기고, 작성자가 담아 둔 시리즈는 그대로다")
    fun updatePost_newSeriesTitleByCoauthor_createsCoauthorSeriesAndKeepsAuthorSeries() {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = saveMutualFollower(author)
        val authorSeriesId = savePersonalSeries(author)
        val postId = createPost(author, mapOf("coauthorIds" to listOf(coauthor.id), "seriesIds" to listOf(authorSeriesId)))

        // When
        updatePost(coauthor, postId, mapOf("newSeriesTitle" to "새 시리즈")).statusCode(HttpStatus.OK.value())

        // Then
        val coauthorSeries = seriesRepository.findPersonalByCreatorId(coauthor.id!!)
        assertThat(coauthorSeries.map { it.title }).containsExactly("새 시리즈")
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId))
            .containsExactlyInAnyOrder(authorSeriesId, coauthorSeries.single().id)
        assertThat(seriesRepository.findPersonalByCreatorId(author.id!!).map { it.id }).containsExactly(authorSeriesId)
    }

    @Test
    @DisplayName("글을 고치면서 시리즈 목록과 새 시리즈 이름을 함께 보내면 목록에 맞춰 담고 뺀 뒤 새 시리즈에도 담는다")
    fun updatePost_seriesIdsWithNewSeriesTitle_replacesSeriesAndAddsNewSeries() {
        // Given
        val author = userRepository.saveTestUser()
        val (keptSeriesId, removedSeriesId) = List(2) { savePersonalSeries(author) }
        val postId = createPost(author, mapOf("seriesIds" to listOf(keptSeriesId, removedSeriesId)))

        // When
        updatePost(author, postId, mapOf("seriesIds" to listOf(keptSeriesId), "newSeriesTitle" to "새 시리즈"))
            .statusCode(HttpStatus.OK.value())

        // Then
        val newSeries = seriesRepository.findPersonalByCreatorId(author.id!!).filter { it.title == "새 시리즈" }
        assertThat(newSeries).hasSize(1)
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactlyInAnyOrder(keptSeriesId, newSeries.single().id)
    }

    @Test
    @DisplayName("새 시리즈 이름을 넣어 비공개로 발행하면 거절하고 글도 시리즈도 만들지 않는다")
    fun createPost_privateWithNewSeriesTitle_rejectsWithoutCreatingPostAndSeries() {
        // Given
        val author = userRepository.saveTestUser()

        // When & Then
        requestCreatePost(author, mapOf("status" to PostStatusEnum.PRIVATE, "newSeriesTitle" to "새 시리즈"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        assertThat(dsl.fetchCount(POSTS)).isZero()
        assertThat(dsl.fetchCount(SERIES)).isZero()
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = [BLANK_SERIES_TITLE, TOO_LONG_SERIES_TITLE])
    @DisplayName("새 시리즈 이름이 공백뿐이거나 41자면 발행을 거절하고 글도 시리즈도 만들지 않는다")
    fun createPost_invalidNewSeriesTitle_returnsBadRequest(newSeriesTitle: String) {
        // Given
        val author = userRepository.saveTestUser()

        // When & Then
        requestCreatePost(author, mapOf("newSeriesTitle" to newSeriesTitle))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        assertThat(dsl.fetchCount(POSTS)).isZero()
        assertThat(dsl.fetchCount(SERIES)).isZero()
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = [BLANK_SERIES_TITLE, TOO_LONG_SERIES_TITLE])
    @DisplayName("새 시리즈 이름이 공백뿐이거나 41자면 수정을 거절하고 글을 고치지도 시리즈를 만들지도 않는다")
    fun updatePost_invalidNewSeriesTitle_returnsBadRequest(newSeriesTitle: String) {
        // Given
        val author = userRepository.saveTestUser()
        val postId = createPost(author, emptyMap())

        // When & Then
        updatePost(author, postId, mapOf("title" to "고친 제목", "newSeriesTitle" to newSeriesTitle))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        assertThat(dsl.fetchCount(POSTS, POSTS.TITLE.eq("고친 제목"))).isZero()
        assertThat(dsl.fetchCount(SERIES)).isZero()
    }

    @Test
    @DisplayName("대표 이미지를 바꾸면서 다룰 수 없는 시리즈를 고르면 수정을 거절하고 이미지 파일을 복사하지도 지우지도 않는다")
    fun updatePost_thumbnailWithOthersSeries_rejectsWithoutTouchingImageFiles() {
        // Given
        val author = userRepository.saveTestUser()
        val postId = createPost(author, emptyMap())
        val currentImageId = saveCurrentThumbnail(postId)
        val uploadedImageId = saveUploadedImage(author)
        val othersSeriesId = savePersonalSeries(userRepository.saveTestUser())

        // When
        val response =
            updatePost(author, postId, mapOf("thumbnailAttachmentId" to uploadedImageId, "seriesIds" to listOf(othersSeriesId)))

        // Then
        response
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))
        assertImagesUntouched(postId, currentImageId, uploadedImageId)
    }

    @Test
    @DisplayName("대표 이미지를 바꾸면서 비공개로 돌리는 글에 새 시리즈 이름을 보내면 수정을 거절하고 이미지 파일을 복사하지도 지우지도 않는다")
    fun updatePost_thumbnailWithNewSeriesTitleOnPrivatePost_rejectsWithoutTouchingImageFiles() {
        // Given
        val author = userRepository.saveTestUser()
        val postId = createPost(author, emptyMap())
        val currentImageId = saveCurrentThumbnail(postId)
        val uploadedImageId = saveUploadedImage(author)

        // When
        val response =
            updatePost(
                author,
                postId,
                mapOf(
                    "thumbnailAttachmentId" to uploadedImageId,
                    "status" to PostStatusEnum.PRIVATE,
                    "newSeriesTitle" to "새 시리즈",
                ),
            )

        // Then
        response
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        assertThat(dsl.fetchCount(SERIES)).isZero()
        assertImagesUntouched(postId, currentImageId, uploadedImageId)
    }

    @Test
    @DisplayName("공개 글을 비공개로 돌리면서 시리즈를 고르면 바꾼 뒤의 상태로 판단해 거절하고 글을 공개로 남긴다")
    fun updatePost_publishedToPrivateWithSeries_rejectsByChangedStatus() {
        // Given
        val author = userRepository.saveTestUser()
        val postId = createPost(author, emptyMap())
        val seriesId = savePersonalSeries(author)

        // When & Then
        updatePost(author, postId, mapOf("status" to PostStatusEnum.PRIVATE, "seriesIds" to listOf(seriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        assertThat(postRepository.findById(postId).orElseThrow().status).isEqualTo(PostStatusEnum.PUBLISHED)
        assertThat(seriesPostRepository.findPostIdsBySeriesId(seriesId)).isEmpty()
    }

    @ParameterizedTest(name = "[{0}]")
    @EnumSource(value = PostStatusEnum::class, names = ["PRIVATE", "DRAFT"])
    @DisplayName("비공개·임시저장 글을 고치면서 새 시리즈 이름을 보내면 거절하고 글을 고치지도 시리즈를 만들지도 않는다")
    fun updatePost_unpublishedPostWithNewSeriesTitle_rejectsWithoutChangingPostAndSeries(status: PostStatusEnum) {
        // Given
        val author = userRepository.saveTestUser()
        val postId = createPost(author, mapOf("status" to status))

        // When & Then
        updatePost(author, postId, mapOf("title" to "고친 제목", "newSeriesTitle" to "새 시리즈"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        val post = postRepository.findById(postId).orElseThrow()
        assertThat(post.title).isEqualTo("글")
        assertThat(post.status).isEqualTo(status)
        assertThat(dsl.fetchCount(SERIES)).isZero()
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["'/api/posts'.post", "'/api/posts/{postId}'.patch"])
    @DisplayName("글 쓰기와 글 수정 API 문서의 403 예시에 시리즈에 담을 수 없는 글 오류가 있다")
    fun apiDocs_postWriteApis_documentSeriesPostNotAllowed(operation: String) {
        // When & Then
        given()
            .get("/v3/api-docs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body(
                "paths.$operation.responses.'403'.content.'application/json'.examples.collect { it.value.value.status }",
                hasItem(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()),
            )
    }

    private fun saveCurrentThumbnail(postId: UUID): UUID {
        val currentImageId =
            attachmentRepository.saveTestAttachment(
                referenceId = postId,
                referenceType = AttachmentReferenceType.POST,
                objectKey = "posts/$postId/image.png",
                status = AttachmentStatus.CONFIRMED,
            ).id!!
        postRepository.updateThumbnailImage(postId, currentImageId)
        return currentImageId
    }

    private fun saveUploadedImage(uploader: User): UUID {
        doReturn(true).`when`(s3StorageService).exists(anyString())
        return attachmentRepository.saveTestAttachment(referenceType = AttachmentReferenceType.POST, uploaderId = uploader.id).id!!
    }

    private fun assertImagesUntouched(
        postId: UUID,
        currentImageId: UUID,
        uploadedImageId: UUID,
    ) {
        assertThat(postRepository.findById(postId).orElseThrow().thumbnailImage).isEqualTo(currentImageId)
        val statusByImageId =
            attachmentRepository.findAllById(listOf(currentImageId, uploadedImageId)).associate { it.id!! to it.status }
        assertThat(statusByImageId)
            .isEqualTo(mapOf(currentImageId to AttachmentStatus.CONFIRMED, uploadedImageId to AttachmentStatus.TMP))
        verify(s3StorageService, never()).deleteObjects(anyList())
        verify(s3StorageService, never()).copyObject(anyString(), anyString())
    }

    private fun saveMutualFollower(user: User): User {
        val follower = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(user, follower))
        userFollowRepository.save(UserFollow(follower, user))
        return follower
    }

    private fun savePersonalSeries(owner: User): UUID =
        seriesRepository.save(Series(creator = owner, organizationId = null, title = "시리즈", description = null)).id!!

    private fun saveOrganizationSeries(organization: Organization): UUID {
        val creator = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, creator, OrganizationRole.MEMBER)
        return seriesRepository.save(
            Series(creator = creator, organizationId = organization.id!!, title = "시리즈", description = null),
        ).id!!
    }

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

    companion object {
        private const val BLANK_SERIES_TITLE = "   "
        private const val TOO_LONG_SERIES_TITLE = "12345678901234567890123456789012345678901"
    }
}
