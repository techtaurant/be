package com.techtaurant.mainserver.attachment.infrastructure.`in`

import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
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
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

@DisplayName("임시 첨부 이미지 미리보기 통합 테스트")
class AttachmentPreviewIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    private val viewer by lazy { userRepository.saveTestUser() }
    private val otherUser by lazy { userRepository.saveTestUser() }
    private val agent by lazy { userRepository.saveTestAgent(jdbcTemplate, viewer) }
    private val otherAgent by lazy { userRepository.saveTestAgent(jdbcTemplate, otherUser) }

    @BeforeEach
    fun stubS3() {
        doReturn(true).`when`(s3StorageService).exists(anyString())
        doReturn(PREVIEW_URL).`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @ParameterizedTest(name = "[{0}]")
    @EnumSource(ViewableImage::class)
    @DisplayName("올린 사람은 연결 전 이미지를, 작성자와 그 에이전트의 운영자 및 공동 저자는 글에 연결된 이미지를 미리 본다")
    fun issueTmpPreviewUrl_viewableImage_returnsPreviewUrl(viewableImage: ViewableImage) {
        // Given
        val imageId =
            when (viewableImage) {
                ViewableImage.UPLOADED_BY_VIEWER -> saveImage(viewer)
                ViewableImage.IN_POST_OF_OWN_AGENT -> saveImage(otherUser, saveDraft(agent))
                ViewableImage.IN_POST_OF_VIEWER -> saveImage(otherUser, saveDraft(viewer))
                ViewableImage.IN_POST_COAUTHORED_BY_VIEWER -> saveImage(otherUser, saveDraft(otherUser, coauthor = viewer))
                ViewableImage.IN_POST_OF_VIEWER_WHO_LEFT_ORGANIZATION ->
                    saveImage(otherUser, saveDraft(viewer, organization = organizationRepository.saveTestOrganization()))
                ViewableImage.WITHOUT_UPLOADER_IN_POST_OF_VIEWER -> saveImage(uploader = null, saveDraft(viewer))
            }
        val ownImageId = saveImage(viewer)

        // When
        val response = previewImage(imageId)
        val listResponse = previewImages(imageId, ownImageId)

        // Then
        response.statusCode(HttpStatus.OK.value())
            .body("data.attachmentId", equalTo(imageId.toString()))
            .body("data.presignedUrl", equalTo(PREVIEW_URL))
        listResponse.statusCode(HttpStatus.OK.value())
            .body("data.attachmentId", contains(imageId.toString(), ownImageId.toString()))
    }

    @ParameterizedTest(name = "[{0}]")
    @EnumSource(HiddenImage::class)
    @DisplayName("미리 볼 수 있는 사람이 아니면 단건과 목록 모두 없는 이미지와 같은 404를 받고 S3에 묻지 않는다")
    fun issueTmpPreviewUrl_hiddenImage_respondsSameAsMissingImage(hiddenImage: HiddenImage) {
        // Given
        val imageId =
            when (hiddenImage) {
                HiddenImage.UPLOADED_BY_OTHER -> saveImage(otherUser)
                HiddenImage.WITHOUT_UPLOADER -> saveImage(uploader = null)
                HiddenImage.UPLOADED_BY_OWN_AGENT -> saveImage(agent)
                HiddenImage.IN_POST_OF_OTHER_AGENT -> saveImage(otherAgent, saveDraft(otherAgent))
                HiddenImage.SELECTED_IN_DRAFT_SETTINGS -> {
                    val postId = saveDraft(otherUser)
                    jdbcTemplate.update(
                        "INSERT INTO post_draft_settings (post_id, coauthor_ids) VALUES (?, ARRAY[?]::uuid[])",
                        postId,
                        viewer.id,
                    )
                    saveImage(otherUser, postId)
                }
                HiddenImage.IN_POST_OF_OTHER -> saveImage(otherUser, saveDraft(otherUser))
                HiddenImage.IN_POST_OF_ORGANIZATION_MANAGED_BY_VIEWER -> {
                    val organization = organizationRepository.saveTestOrganization()
                    organizationMemberRepository.saveTestMember(organization, viewer, OrganizationRole.ADMIN)
                    organizationMemberRepository.saveTestMember(organization, otherUser, OrganizationRole.MEMBER)
                    saveImage(otherUser, saveDraft(otherUser, organization = organization))
                }
                HiddenImage.UPLOADED_BY_VIEWER_IN_POST_OF_OTHER -> saveImage(viewer, saveDraft(otherUser))
            }
        val ownImageId =
            if (hiddenImage == HiddenImage.IN_POST_OF_OTHER_AGENT) saveImage(agent, saveDraft(agent)) else saveImage(viewer)

        // When & Then
        assertSameNotFound(previewImage(imageId), previewImage(UUID.randomUUID()))
        assertSameNotFound(previewImages(ownImageId, imageId), previewImages(ownImageId, UUID.randomUUID()))
        verify(s3StorageService, never()).exists(anyString())
        verify(s3StorageService, never()).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("글에 확정된 이미지는 작성자가 단건이나 목록으로 미리 보려 하면 400을 받는다")
    fun issueTmpPreviewUrl_confirmedImage_returnsBadRequest() {
        // Given
        val postId = saveDraft(viewer)
        val confirmedImageId =
            attachmentRepository.saveTestAttachment(
                referenceId = postId,
                referenceType = AttachmentReferenceType.POST,
                objectKey = "posts/$postId/image.png",
                status = AttachmentStatus.CONFIRMED,
                uploaderId = viewer.id,
            ).id!!

        // When & Then
        listOf(previewImage(confirmedImageId), previewImages(saveImage(viewer), confirmedImageId)).forEach { response ->
            response.statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        }
    }

    @Test
    @DisplayName("같은 글의 이미지는 여러 장을 한 번에 미리 봐도 한 장일 때보다 조회가 늘지 않는다")
    fun issueTmpPreviewUrls_imagesOfSamePost_doesNotAddStatements() {
        // Given
        val postId = saveDraft(otherUser, coauthor = viewer)
        val imageIds = List(5) { saveImage(otherUser, postId) }.toTypedArray()

        // When
        val statementCountOfOneImage =
            sqlStatementCounter.countStatements { previewImages(imageIds.first()).statusCode(HttpStatus.OK.value()) }
        val statementCountOfImages =
            sqlStatementCounter.countStatements { previewImages(*imageIds).statusCode(HttpStatus.OK.value()) }

        // Then
        assertThat(statementCountOfImages).isEqualTo(statementCountOfOneImage)
    }

    @Test
    @DisplayName("운영자가 미리 볼 수 없는 이미지가 목록에 섞이면 목록 전체가 404를 반환한다")
    fun issueTmpPreviewUrls_postsOfDifferentOperators_returnsNotFoundForWholeList() {
        // Given
        val allowed = saveImage(agent, saveDraft(agent))
        val unavailable = saveImage(otherAgent, saveDraft(otherAgent))

        // When
        val response = previewImages(unavailable, allowed)
        val missing = previewImages(UUID.randomUUID(), allowed)

        // Then
        assertSameNotFound(response, missing)
        verify(s3StorageService, never()).exists(anyString())
        verify(s3StorageService, never()).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("운영자가 에이전트의 여러 글에 연결된 이미지를 미리 봐도 조회 수는 한 글일 때와 같다")
    fun issueTmpPreviewUrls_multipleAgentPosts_doesNotAddStatements() {
        // Given
        val imageIds = List(5) { saveImage(agent, saveDraft(agent)) }.toTypedArray()

        // When
        val onePost =
            sqlStatementCounter.countStatements { previewImages(imageIds.first()).statusCode(HttpStatus.OK.value()) }
        val severalPosts =
            sqlStatementCounter.countStatements {
                previewImages(*imageIds).statusCode(HttpStatus.OK.value())
                    .body("data.attachmentId", equalTo(imageIds.map(UUID::toString)))
            }

        // Then
        assertThat(onePost).isPositive()
        assertThat(severalPosts).isEqualTo(onePost)
    }

    private fun assertSameNotFound(
        response: ValidatableResponse,
        missingImageResponse: ValidatableResponse,
    ) {
        response.statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(DefaultStatus.NOT_FOUND.getCustomStatusCode()))
        missingImageResponse.statusCode(HttpStatus.NOT_FOUND.value())
        assertThat(response.extract().asString()).isEqualTo(missingImageResponse.extract().asString())
    }

    private fun saveDraft(
        author: User,
        coauthor: User? = null,
        organization: Organization? = null,
    ): UUID {
        val draft =
            postRepository.save(
                Post(
                    title = "제목",
                    content = "본문",
                    author = author,
                    status = PostStatusEnum.DRAFT,
                    organizationId = organization?.id,
                ),
            )
        postCoauthorRepository.saveCoauthors(draft.id!!, listOfNotNull(coauthor?.id))
        return draft.id!!
    }

    private fun saveImage(
        uploader: User?,
        postId: UUID? = null,
    ): UUID =
        attachmentRepository.saveTestAttachment(
            referenceId = postId,
            referenceType = AttachmentReferenceType.POST,
            uploaderId = uploader?.id,
        ).id!!

    private fun previewImage(imageId: UUID): ValidatableResponse =
        jwtTokenProvider.requestAs(viewer).get("/api/attachments/{attachmentId}/preview-url", imageId).then()

    private fun previewImages(vararg imageIds: UUID): ValidatableResponse =
        jwtTokenProvider.requestAs(viewer)
            .contentType("application/json")
            .body(mapOf("attachmentIds" to imageIds.toList()))
            .post("/api/attachments/preview-urls")
            .then()

    enum class ViewableImage {
        UPLOADED_BY_VIEWER,
        IN_POST_OF_OWN_AGENT,
        IN_POST_OF_VIEWER,
        IN_POST_COAUTHORED_BY_VIEWER,
        IN_POST_OF_VIEWER_WHO_LEFT_ORGANIZATION,
        WITHOUT_UPLOADER_IN_POST_OF_VIEWER,
    }

    enum class HiddenImage {
        UPLOADED_BY_OTHER,
        WITHOUT_UPLOADER,
        UPLOADED_BY_OWN_AGENT,
        IN_POST_OF_OTHER_AGENT,
        SELECTED_IN_DRAFT_SETTINGS,
        IN_POST_OF_OTHER,
        IN_POST_OF_ORGANIZATION_MANAGED_BY_VIEWER,
        UPLOADED_BY_VIEWER_IN_POST_OF_OTHER,
    }

    companion object {
        private const val PREVIEW_URL = "https://s3.example.com/image"
    }
}
