package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

@DisplayName("글 응답의 읽는 시간과 대표 이미지 여부 통합 테스트")
class PostReadingMinutesAndThumbnailIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @BeforeEach
    fun stubS3() {
        doReturn(IMAGE_URL).`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("본문이 2,000자를 넘는 글은 목록의 본문이 잘려도 목록과 상세의 읽는 시간이 같다")
    fun getPosts_contentLongerThanListLimit_returnsSameReadingMinutesAsDetail() {
        // Given
        val postId = savePost(content = "가".repeat(3_001)).id!!

        // When
        val listResponse = getPosts()
        val detailResponse = getPostDetail(postId)

        // Then
        listResponse.body("${listItem(postId)}.content.length()", equalTo(2_000))
        detailResponse.body("data.content.length()", equalTo(3_001))
        listResponse.body("${listItem(postId)}.readingMinutes", equalTo(7))
        detailResponse.body("data.readingMinutes", equalTo(7))
    }

    @Test
    @DisplayName("글 목록은 본문 이미지나 지정한 대표 이미지가 있는 글만 대표 이미지가 있다고 알려 준다")
    fun getPosts_imagePresence_returnsHasThumbnail() {
        // Given
        val postWithoutImage = savePost(content = "이미지가 없는 본문")
        val postWithContentImage = savePost(content = "본문")
        postWithContentImage.content = "<img src=\"${saveConfirmedImage(postWithContentImage.id!!)}\" />"
        postRepository.save(postWithContentImage)
        val postWithDesignatedImage = savePost(content = "본문에는 이미지가 없는 글")
        postRepository.updateThumbnailImage(
            postWithDesignatedImage.id!!,
            saveConfirmedImage(postWithDesignatedImage.id!!),
        )

        // When
        val response = getPosts()

        // Then
        response
            .body("${listItem(postWithoutImage.id!!)}.thumbnailUrl", endsWith(DEFAULT_THUMBNAIL_PATH))
            .body("${listItem(postWithContentImage.id!!)}.thumbnailUrl", equalTo(IMAGE_URL))
            .body("${listItem(postWithDesignatedImage.id!!)}.thumbnailUrl", equalTo(IMAGE_URL))
            .body("${listItem(postWithoutImage.id!!)}.hasThumbnail", equalTo(false))
            .body("${listItem(postWithContentImage.id!!)}.hasThumbnail", equalTo(true))
            .body("${listItem(postWithDesignatedImage.id!!)}.hasThumbnail", equalTo(true))
    }

    private fun savePost(content: String): Post =
        postRepository.save(Post(title = "글", content = content, author = userRepository.saveTestUser()))

    private fun saveConfirmedImage(postId: UUID): UUID =
        attachmentRepository.saveTestAttachment(
            referenceId = postId,
            referenceType = AttachmentReferenceType.POST,
            objectKey = "posts/$postId/image.png",
            status = AttachmentStatus.CONFIRMED,
        ).id!!

    private fun getPosts(): ValidatableResponse =
        jwtTokenProvider.requestAs(null)
            .`when`()
            .get("/open-api/posts")
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun getPostDetail(postId: UUID): ValidatableResponse =
        jwtTokenProvider.requestAs(null)
            .`when`()
            .get("/open-api/posts/{postId}", postId)
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun listItem(postId: UUID): String = "data.content.find { it.id == '$postId' }"

    companion object {
        private const val IMAGE_URL = "https://example.com/image.png"
        private const val DEFAULT_THUMBNAIL_PATH = "/static/images/post-thumbnail.png"
    }
}
