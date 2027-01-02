package com.techtaurant.mainserver.attachment.infrastructure.`in`

import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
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
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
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
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

abstract class AttachmentLinkTestBase : IntegrationTest() {
    @Autowired protected lateinit var attachmentRepository: AttachmentRepository

    @Autowired protected lateinit var userRepository: UserRepository

    @Autowired protected lateinit var postRepository: PostRepository

    @Autowired private lateinit var organizationRepository: OrganizationRepository

    @Autowired private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired protected lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired protected lateinit var jdbcTemplate: JdbcTemplate

    @MockitoBean protected lateinit var s3StorageService: S3StorageService

    protected val author by lazy { userRepository.saveTestUser() }
    protected val admin by lazy { userRepository.save(userRepository.saveTestUser().apply { role = UserRole.ADMIN }) }

    private val organizationOfAdmin by lazy {
        organizationRepository.saveTestOrganization()
            .also { organizationMemberRepository.saveTestMember(it, admin, OrganizationRole.ADMIN) }
    }

    @BeforeEach
    fun stubS3() {
        doReturn(true).`when`(s3StorageService).exists(anyString())
        doReturn("https://s3.example.com/image").`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    protected fun assertImageRejected(
        target: ImageTarget,
        imageId: UUID,
    ) {
        val imagesBefore = findAllRows("attachments")
        val missingImageResponse = saveImageTo(target, UUID.randomUUID())
        val response = saveImageTo(target, imageId)

        response.statusCode(404)
            .body("status", equalTo(DefaultStatus.NOT_FOUND.getCustomStatusCode()))
        missingImageResponse.statusCode(404)
        assertThat(response.extract().asString()).isEqualTo(missingImageResponse.extract().asString())
        assertThat(findAllRows("attachments")).isEqualTo(imagesBefore)
        verify(s3StorageService, never()).copyObject(anyString(), anyString())
    }

    protected fun saveImageTo(
        target: ImageTarget,
        imageId: UUID,
    ): ValidatableResponse =
        when (target) {
            ImageTarget.NEW_DRAFT ->
                requestWithBody(admin, postBodyOf(imageId) + ("status" to PostStatusEnum.DRAFT)).post("/api/posts").then()
            ImageTarget.SAVED_DRAFT ->
                requestWithBody(admin, postBodyOf(imageId)).patch("/api/posts/{id}", saveDraft(admin)).then()
            ImageTarget.CREATED_DRAFT ->
                requestWithBody(admin, postBodyOf(imageId)).post("/api/posts/drafts").then()
            ImageTarget.REPLACED_DRAFT ->
                requestWithBody(admin, postBodyOf(imageId)).put("/api/posts/drafts/{id}", saveDraft(admin)).then()
            ImageTarget.NEW_POST ->
                requestWithBody(admin, postBodyOf(imageId) + ("status" to PostStatusEnum.PUBLISHED)).post("/api/posts").then()
            ImageTarget.PROFILE ->
                requestWithBody(admin, mapOf("serviceProfileImageAttachmentId" to imageId)).patch("/api/users/me").then()
            ImageTarget.COMPANY ->
                requestWithBody(
                    admin,
                    mapOf("name" to "회사", "email" to "company@example.com", "serviceProfileImageAttachmentId" to imageId),
                ).post("/admin/companies").then()
            ImageTarget.ORGANIZATION ->
                requestWithBody(admin, mapOf("logoAttachmentId" to imageId))
                    .patch("/api/organizations/{organizationId}", organizationOfAdmin.id).then()
        }

    protected fun saveDraft(writer: User): UUID =
        postRepository.save(Post(title = "제목", content = "본문", author = writer, status = PostStatusEnum.DRAFT)).id!!

    protected fun findAllRows(tableName: String): List<String> =
        jdbcTemplate.queryForList("SELECT to_jsonb(t)::text FROM $tableName t ORDER BY 1", String::class.java)

    protected fun postBodyOf(vararg imageIds: UUID): Map<String, Any?> =
        mapOf(
            "title" to "제목",
            "content" to imageIds.joinToString("\n") { "<img src=\"$it\" />" },
            "attachmentIds" to imageIds.toList(),
        )

    protected fun requestWithBody(
        user: User,
        body: Map<String, Any?>,
    ) = jwtTokenProvider.requestAs(user).contentType("application/json").body(body)
}

enum class ImageTarget(val referenceType: AttachmentReferenceType) {
    NEW_DRAFT(AttachmentReferenceType.POST),
    SAVED_DRAFT(AttachmentReferenceType.POST),
    CREATED_DRAFT(AttachmentReferenceType.POST),
    REPLACED_DRAFT(AttachmentReferenceType.POST),
    NEW_POST(AttachmentReferenceType.POST),
    PROFILE(AttachmentReferenceType.USER),
    COMPANY(AttachmentReferenceType.USER),
    ORGANIZATION(AttachmentReferenceType.ORGANIZATION),
}

@DisplayName("첨부 이미지 연결 통합 테스트")
class AttachmentLinkIntegrationTest : AttachmentLinkTestBase() {
    @ParameterizedTest(name = "[{0}]")
    @EnumSource(ImageTarget::class)
    @DisplayName("사용할 수 없는 이미지를 저장하면 404를 반환하고 기존 첨부는 그대로 유지한다")
    fun saveImageTo_imageOfOtherUploader_respondsSameAsMissingImage(target: ImageTarget) {
        // Given
        val imageId = attachmentRepository.saveTestAttachment(referenceType = target.referenceType, uploaderId = author.id).id!!

        // When & Then
        assertImageRejected(target, imageId)
    }

    @Test
    @DisplayName("운영자는 자기 에이전트가 작성한 글의 임시 이미지를 한 장씩 또는 목록으로 미리 본다")
    fun issueTmpPreviewUrl_agentOperator_returnsLinkedImage() {
        // Given
        val agent = userRepository.saveTestAgent(jdbcTemplate, author)
        val postId = saveDraft(agent)
        val imageId = attachmentRepository.saveTestAttachment(postId, AttachmentReferenceType.POST, uploaderId = agent.id).id!!

        // When
        val single = jwtTokenProvider.requestAs(author).get("/api/attachments/{id}/preview-url", imageId)
        val list = requestWithBody(author, mapOf("attachmentIds" to listOf(imageId))).post("/api/attachments/preview-urls")

        // Then
        single.then().statusCode(200).body("data.attachmentId", equalTo(imageId.toString()))
        list.then().statusCode(200).body("data.attachmentId", equalTo(listOf(imageId.toString())))
    }
}
