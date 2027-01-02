package com.techtaurant.mainserver.attachment.infrastructure.`in`

import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.base.awaitRequestWaitingForThisTransaction
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.application.PostWriteService
import com.techtaurant.mainserver.post.dto.UpdatePostRequest
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.user.entity.User
import io.restassured.http.Method
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("첨부 이미지 저장과 발행 통합 테스트")
class AttachmentSaveIntegrationTest : AttachmentLinkTestBase() {
    @Autowired private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired private lateinit var postWriteService: PostWriteService

    @Autowired private lateinit var transactionTemplate: TransactionTemplate

    @BeforeEach
    fun stubUpload() {
        doReturn("https://s3.example.com/upload")
            .`when`(s3StorageService).generatePresignedUploadUrl(anyString(), anyString(), anyLong(), anyLong())
    }

    @ParameterizedTest(name = "[{0}] {1}")
    @MethodSource("targetsAndUnlinkableImages")
    @DisplayName("연결할 수 없는 이미지는 저장 대상에 관계없이 404를 반환하고 기존 첨부를 유지한다")
    fun saveImageTo_unlinkableImage_respondsSameAsMissingImage(
        target: ImageTarget,
        unlinkableImage: UnlinkableImage,
    ) {
        // Given
        val imageId =
            when (unlinkableImage) {
                UnlinkableImage.UPLOADED_BY_OTHER_FOR_OTHER_TYPE ->
                    saveImage(author, AttachmentReferenceType.entries.first { it != target.referenceType })
                UnlinkableImage.WITHOUT_UPLOADER -> saveImage(uploader = null, target.referenceType)
            }

        // When & Then
        assertImageRejected(target, imageId)
    }

    @Test
    @DisplayName("작성자가 올린 이미지는 미리 보기, 임시 저장, 다시 미리 보기를 거쳐 발행하면 글에 확정되고 올린 사람 기록이 남는다")
    fun previewSaveAndPublishPost_ownImages_confirmsImages() {
        // Given
        val bodyImageId = uploadImage(author, AttachmentReferenceType.POST)
        val thumbnailId = uploadImage(author, AttachmentReferenceType.POST)
        val uploaderIdByImageId = listOf(bodyImageId, thumbnailId).associateWith { author.id }
        val postBody = postBodyOf(bodyImageId) + ("thumbnailAttachmentId" to thumbnailId)

        // When & Then
        previewImages(author, listOf(bodyImageId, thumbnailId)).statusCode(HttpStatus.OK.value())

        val postId = createdIdOf(createPost(author, postBody + ("status" to PostStatusEnum.DRAFT)))
        assertImages(uploaderIdByImageId, postId, AttachmentStatus.TMP)
        previewImages(author, listOf(bodyImageId, thumbnailId)).statusCode(HttpStatus.OK.value())

        updatePost(author, postId, postBody + ("status" to PostStatusEnum.PUBLISHED)).statusCode(HttpStatus.OK.value())
        assertImages(uploaderIdByImageId, postId, AttachmentStatus.CONFIRMED)
        jwtTokenProvider.requestAs(null).get("/open-api/posts/{postId}", postId).then()
            .body("data.attachmentPresignedUrls.attachmentId", containsInAnyOrder(bodyImageId.toString(), thumbnailId.toString()))
    }

    @ParameterizedTest(name = "[{0}]")
    @EnumSource(PostStatusEnum::class, names = ["DRAFT", "PUBLISHED"])
    @DisplayName("공동 저자는 이미 글에 연결된 이미지를 그대로 두고 자기 이미지를 더해 저장하거나 발행하며, 이미지마다 올린 사람 기록은 그대로다")
    fun updatePost_coauthorAddsImage_keepsLinkedImages(status: PostStatusEnum) {
        // Given
        val coauthor = userRepository.saveTestUser()
        val postId = saveDraft(author)
        postCoauthorRepository.saveCoauthors(postId, listOf(coauthor.id!!))
        val authorImageId = saveImage(author, referenceId = postId)
        val imageIdWithoutUploader = saveImage(uploader = null, referenceId = postId)
        val coauthorImageId = uploadImage(coauthor, AttachmentReferenceType.POST)

        // When
        val response =
            updatePost(
                coauthor,
                postId,
                postBodyOf(authorImageId, imageIdWithoutUploader, coauthorImageId) + ("status" to status),
            )

        // Then
        response.statusCode(HttpStatus.OK.value())
        assertImages(
            mapOf(authorImageId to author.id, imageIdWithoutUploader to null, coauthorImageId to coauthor.id),
            postId,
            if (status == PostStatusEnum.DRAFT) AttachmentStatus.TMP else AttachmentStatus.CONFIRMED,
        )
    }

    @ParameterizedTest(name = "[{0}]")
    @EnumSource(ImageTarget::class, names = ["PROFILE", "COMPANY", "ORGANIZATION"])
    @DisplayName("자기가 올린 이미지로 프로필과 조직 이미지를 바꾸고, 관리자는 자기가 올린 이미지로 회사 계정을 만든다")
    fun saveImageTo_ownImage_confirmsImage(target: ImageTarget) {
        // Given
        val imageId = uploadImage(admin, target.referenceType)

        // When
        val statusCode = saveImageTo(target, imageId).extract().statusCode()

        // Then
        assertThat(statusCode).isIn(HttpStatus.OK.value(), HttpStatus.CREATED.value())
        assertImages(mapOf(imageId to admin.id), findOwnerIdOfImage(target, imageId), AttachmentStatus.CONFIRMED)
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource("PATCH, DRAFT", "PATCH, PUBLISHED", "PUT, DRAFT")
    @DisplayName("이미지를 함께 저장하지 못하면 글 내용, 썸네일, 발행 설정, 첨부가 모두 그대로다")
    fun savePost_ownAndOthersImages_changesNothing(
        method: Method,
        status: PostStatusEnum,
    ) {
        // Given
        val postId =
            if (status == PostStatusEnum.DRAFT) {
                createdIdOf(createDraft(author, mapOf("title" to "제목", "tags" to listOf("Kotlin"))))
            } else {
                postRepository.save(Post(title = "제목", content = "본문", author = author, status = status)).id!!
            }
        postRepository.updateThumbnailImage(postId, saveImage(author, referenceId = postId))
        val ownImageId = saveImage(author)
        val othersImageId = saveImage(userRepository.saveTestUser())
        val tableNames = listOf("posts", "post_draft_settings", "attachments")
        val rowsBefore = tableNames.map(::findAllRows)

        // When
        val response =
            savePostWith(
                method,
                postId,
                postBodyOf(ownImageId, othersImageId) + mapOf("title" to "고친 제목", "thumbnailAttachmentId" to ownImageId),
            )

        // Then
        response.statusCode(HttpStatus.NOT_FOUND.value())
        assertThat(tableNames.map(::findAllRows)).isEqualTo(rowsBefore)
        verify(s3StorageService, never()).copyObject(anyString(), anyString())
        verify(s3StorageService, never()).deleteObjects(anyList())
    }

    @ParameterizedTest(name = "{0}로 저장, 공동 저자가 발행: {1}")
    @CsvSource("PATCH, false", "PATCH, true", "PUT, false")
    @DisplayName("작성자나 공동 저자가 상태만 보내 임시 글을 발행하면 글에 연결된 이미지는 올린 사람과 관계없이 모두 확정된다")
    fun updatePost_publishDraftWithStatusOnly_confirmsLinkedImagesOfEveryUploader(
        method: Method,
        isPublishedByCoauthor: Boolean,
    ) {
        // Given
        val coauthor = userRepository.saveTestUser()
        val postId = saveDraft(author)
        postCoauthorRepository.saveCoauthors(postId, listOf(coauthor.id!!))
        val authorImageId = saveImage(author, referenceId = postId)
        val coauthorImageId = saveImage(coauthor, referenceId = postId)
        val thumbnailIdWithoutUploader = saveImage(uploader = null, referenceId = postId)
        val postBody = postBodyOf(authorImageId, coauthorImageId) + ("thumbnailAttachmentId" to thumbnailIdWithoutUploader)
        savePostWith(method, postId, postBody).statusCode(HttpStatus.OK.value())
        jwtTokenProvider.requestAs(author).get("/api/posts/drafts/{postId}", postId).then()
            .statusCode(HttpStatus.OK.value())
            .body("data.content", equalTo(postBody.getValue("content")))
            .body("data.thumbnailAttachmentId", equalTo(thumbnailIdWithoutUploader.toString()))
        val imageIds = listOf(authorImageId, coauthorImageId, thumbnailIdWithoutUploader)
        previewImages(author, imageIds)
            .statusCode(HttpStatus.OK.value())
            .body("data.attachmentId", equalTo(imageIds.map(UUID::toString)))

        // When
        val publisher = if (isPublishedByCoauthor) coauthor else author
        val response = updatePost(publisher, postId, mapOf("status" to PostStatusEnum.PUBLISHED))

        // Then
        response.statusCode(HttpStatus.OK.value())
        assertImages(
            mapOf(authorImageId to author.id, coauthorImageId to coauthor.id, thumbnailIdWithoutUploader to null),
            postId,
            AttachmentStatus.CONFIRMED,
        )
    }

    @Test
    @DisplayName("한 사람이 같은 이미지를 서로 다른 두 글에 동시에 처음 붙이면 먼저 끝난 글에만 연결되고 나중 요청은 400을 받는다")
    fun updatePost_sameImageLinkedConcurrently_linksToFirstPostOnly() {
        // Given
        val firstPostId = saveDraft(author)
        val secondPostId = saveDraft(author)
        val imageId = saveImage(author)

        // When
        val secondRequest =
            transactionTemplate.execute {
                // 첫 요청이 아직 커밋하지 않은 순간에 두 번째 요청이 끼어들게 한다.
                postWriteService.updatePost(
                    firstPostId,
                    UpdatePostRequest(content = "<img src=\"$imageId\" />", attachmentIds = listOf(imageId)),
                    author.id!!,
                )
                CompletableFuture
                    .supplyAsync { updatePost(author, secondPostId, postBodyOf(imageId)).extract().statusCode() }
                    .also {
                        jdbcTemplate.awaitRequestWaitingForThisTransaction(it)
                        assertThat(it.isDone).isFalse()
                    }
            }

        // Then
        assertThat(secondRequest).succeedsWithin(10, TimeUnit.SECONDS).isEqualTo(HttpStatus.BAD_REQUEST.value())
        assertImages(mapOf(imageId to author.id), firstPostId, AttachmentStatus.TMP)
    }

    private fun findOwnerIdOfImage(
        target: ImageTarget,
        imageId: UUID,
    ): UUID {
        val query =
            if (target == ImageTarget.ORGANIZATION) {
                "SELECT id FROM organizations WHERE logo_attachment_id = ?"
            } else {
                "SELECT id FROM users WHERE service_profile_image_attachment_id = ?"
            }
        return jdbcTemplate.queryForObject(query, UUID::class.java, imageId)!!
    }

    private fun assertImages(
        uploaderIdByImageId: Map<UUID, UUID?>,
        referenceId: UUID,
        status: AttachmentStatus,
    ) {
        val images = attachmentRepository.findAllById(uploaderIdByImageId.keys)
        assertThat(images.map { it.referenceId to it.status }).hasSameSizeAs(uploaderIdByImageId.keys).containsOnly(referenceId to status)
        val recordedUploaderIds =
            jdbcTemplate.queryForList("SELECT id, (to_jsonb(a)->>'uploader_id')::uuid AS uploader_id FROM attachments a")
                .associate { it["id"] to it["uploader_id"] }
        assertThat(recordedUploaderIds).containsAllEntriesOf(uploaderIdByImageId)
    }

    private fun saveImage(
        uploader: User?,
        referenceType: AttachmentReferenceType = AttachmentReferenceType.POST,
        referenceId: UUID? = null,
    ): UUID =
        attachmentRepository.saveTestAttachment(
            referenceId = referenceId,
            referenceType = referenceType,
            uploaderId = uploader?.id,
        ).id!!

    private fun uploadImage(
        uploader: User,
        referenceType: AttachmentReferenceType,
    ): UUID =
        requestWithBody(
            uploader,
            mapOf("fileName" to "image.png", "contentType" to "image/png", "fileSize" to 1024, "referenceType" to referenceType),
        ).post("/api/attachments/presigned-url").then()
            .statusCode(HttpStatus.OK.value())
            .extract().path<String>("data.attachmentId").let(UUID::fromString)

    private fun previewImages(
        viewer: User,
        imageIds: List<UUID>,
    ): ValidatableResponse = requestWithBody(viewer, mapOf("attachmentIds" to imageIds)).post("/api/attachments/preview-urls").then()

    private fun createPost(
        writer: User,
        body: Map<String, Any?>,
    ): ValidatableResponse = requestWithBody(writer, body).post("/api/posts").then()

    private fun updatePost(
        editor: User,
        postId: UUID,
        body: Map<String, Any?>,
    ): ValidatableResponse = requestWithBody(editor, body).patch("/api/posts/{postId}", postId).then()

    private fun createDraft(
        writer: User,
        body: Map<String, Any?>,
    ): ValidatableResponse = requestWithBody(writer, body).post("/api/posts/drafts").then()

    private fun replaceDraft(
        writer: User,
        postId: UUID,
        body: Map<String, Any?>,
    ): ValidatableResponse = requestWithBody(writer, body).put("/api/posts/drafts/{postId}", postId).then()

    private fun savePostWith(
        method: Method,
        postId: UUID,
        body: Map<String, Any?>,
    ): ValidatableResponse = if (method == Method.PUT) replaceDraft(author, postId, body) else updatePost(author, postId, body)

    private fun createdIdOf(response: ValidatableResponse): UUID =
        response.statusCode(HttpStatus.CREATED.value()).extract().path<String>("data.id").let(UUID::fromString)

    enum class UnlinkableImage {
        UPLOADED_BY_OTHER_FOR_OTHER_TYPE,
        WITHOUT_UPLOADER,
    }

    companion object {
        @JvmStatic
        fun targetsAndUnlinkableImages(): List<Arguments> =
            ImageTarget.entries.flatMap { target -> UnlinkableImage.entries.map { Arguments.of(target, it) } }
    }
}
