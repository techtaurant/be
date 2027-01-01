package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import com.techtaurant.mainserver.jooq.tables.PostTags.Companion.POST_TAGS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.application.ExpiredDraftCleanupService
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.http.Method
import io.restassured.path.json.JsonPath
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@DisplayName("방을 만들지 않는 임시 저장 통합 테스트")
class PostDraftIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var organizationRepository: OrganizationRepository

    @Autowired private lateinit var attachmentRepository: AttachmentRepository

    @Autowired private lateinit var expiredDraftCleanupService: ExpiredDraftCleanupService

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var dsl: DSLContext

    private lateinit var author: User

    @BeforeEach
    fun saveAuthor() {
        author = userRepository.saveTestUser()
    }

    @Test
    @DisplayName("처음 보는 태그와 새 카테고리 경로로 임시 저장하면 쓴 글자만 남고 태그와 카테고리는 생기지 않는다")
    fun createDraft_newTagsAndCategoryPath_createsNoTagOrCategory() {
        // When
        val postId = createDraft(mapOf("tags" to listOf("PostgreSQL", " #새 방 이름 "), "categoryPath" to "PostgreSQL/성능/"))

        // Then
        assertThat(listOf(TAGS, CATEGORIES, POST_TAGS).map(dsl::fetchCount)).containsOnly(0)
        assertThat(settingsOf(postId))
            .containsEntry("tag_names", listOf("PostgreSQL", " #새 방 이름 "))
            .containsEntry("category_path", "PostgreSQL/성능/")
    }

    @Test
    @DisplayName("제목과 본문을 비우거나 보내지 않고 임시 저장하면 임시 저장 목록의 제목과 본문이 빈 글자다")
    fun createDraft_emptyTitleAndContent_listsEmptyTitle() {
        // Given
        createDraft(mapOf("title" to "", "content" to ""))
        createDraft(emptyMap())

        // When
        val drafts = request(Method.GET, DRAFTS_PATH, null).jsonPath()

        // Then
        assertThat(drafts.getList<String>("data.content.title")).containsExactly("", "")
        assertThat(drafts.getList<String>("data.content.contentPreview")).containsExactly("", "")
    }

    @Test
    @DisplayName("멤버가 아닌 조직, 서로 팔로우하지 않는 사람, 없는 시리즈를 골라도 임시 저장된다")
    fun createDraft_unqualifiedSelections_savesAsIs() {
        // Given
        val organizationId = organizationRepository.saveTestOrganization().id!!
        val strangerId = userRepository.saveTestUser().id!!
        val missingSeriesId = UUID.randomUUID()

        // When
        val postId =
            createDraft(mapOf("organizationId" to organizationId, "coauthorIds" to listOf(strangerId), "seriesId" to missingSeriesId))

        // Then
        assertThat(settingsOf(postId))
            .containsEntry("organization_id", organizationId.toString())
            .containsEntry("coauthor_ids", listOf(strangerId.toString()))
            .containsEntry("series_id", missingSeriesId.toString())
    }

    @Test
    @DisplayName("길이나 개수를 넘기거나 함께 보낼 수 없는 값을 보내면 400을 받고 글이 생기지 않는다")
    fun createDraft_invalidFields_returnsBadRequestWithoutCreatingPost() {
        // Given
        val invalidBodies =
            listOf(
                mapOf("title" to "가".repeat(201)),
                mapOf("subtitle" to "가".repeat(201)),
                mapOf("categoryPath" to "가".repeat(501)),
                mapOf("tags" to List(11) { "태그$it" }),
                mapOf("tags" to listOf("가".repeat(51))),
                mapOf("coauthorIds" to List(11) { UUID.randomUUID() }),
                mapOf("newSeriesTitle" to "가".repeat(41)),
                mapOf("seriesId" to UUID.randomUUID(), "newSeriesTitle" to "인덱스 깊이 읽기"),
                mapOf("publishStatus" to PostStatusEnum.DRAFT),
            )

        // When
        val errors = invalidBodies.associateWith { body -> errorOf(request(Method.POST, DRAFTS_PATH, body)) }

        // Then
        assertThat(errors).allSatisfy { _, error -> assertThat(error).isEqualTo(400 to 400) }
        assertThat(dsl.fetchCount(POSTS)).isZero()
    }

    @Test
    @DisplayName("본문에 임시 이미지가 든 글을 임시 저장하면 이미지가 이 글에 묶이고 임시 상태로 남는다")
    fun createDraft_tmpImageInContent_claimsImageAsTmp() {
        // Given
        val attachmentId = saveTmpAttachment()

        // When
        val postId = createDraft(mapOf("content" to "![그림]($attachmentId)", "attachmentIds" to listOf(attachmentId)))

        // Then
        val attachment = attachmentRepository.findAllById(listOf(attachmentId)).single()
        assertThat(attachment.referenceId).isEqualTo(postId)
        assertThat(attachment.status).isEqualTo(AttachmentStatus.TMP)
        assertThat(attachment.objectKey).startsWith("tmp/")
    }

    @Test
    @DisplayName("임시 저장 글을 지우거나 14일이 지나 정리되면 발행 설정도 사라진다")
    fun deletePostAndDeleteExpiredDrafts_draftWithSettings_deletesSettings() {
        // Given
        val deletedDraftId = createDraft(emptyMap())
        val expiredDraftId = createDraft(emptyMap())
        val expiredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(15)
        dsl.update(POSTS).set(POSTS.UPDATED_AT_UTC, expiredAt).where(POSTS.ID.eq(expiredDraftId)).execute()
        assertThat(dsl.fetchCount(DSL.table("post_draft_settings"))).isEqualTo(2)

        // When
        request(Method.DELETE, "/api/posts/$deletedDraftId", null)
        expiredDraftCleanupService.deleteExpiredDrafts(limit = 100, authorId = null)

        // Then
        assertThat(dsl.fetchCount(DSL.table("post_draft_settings"))).isZero()
    }

    @Test
    @DisplayName("로그인하지 않고 임시 저장하면 401을 받는다")
    fun createDraft_withoutLogin_returnsUnauthorized() {
        // When
        val response = request(Method.POST, DRAFTS_PATH, emptyMap(), requester = null)

        // Then
        assertThat(errorOf(response)).isEqualTo(401 to 3008)
    }

    private fun createDraft(body: Map<String, Any?>): UUID = createdIdOf(request(Method.POST, DRAFTS_PATH, body))

    private fun createdIdOf(response: Response): UUID {
        assertThat(response.statusCode).isEqualTo(201)
        return UUID.fromString(response.path("data.id"))
    }

    private fun request(
        method: Method,
        path: String,
        body: Map<String, Any?>?,
        requester: User? = author,
    ): Response =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .apply { body?.let(::body) }
            .request(method, path)

    private fun errorOf(response: Response): Pair<Int, Int> = response.statusCode to response.path("status")

    private fun settingsOf(postId: UUID): Map<String, Any?> {
        val settingsJson = dsl.fetchSingle("SELECT to_jsonb(s)::text FROM post_draft_settings s WHERE s.post_id = ?", postId)
        return JsonPath.from(settingsJson.get(0, String::class.java)).getMap("")
    }

    private fun saveTmpAttachment(): UUID =
        attachmentRepository.save(
            Attachment(
                referenceId = null,
                referenceType = AttachmentReferenceType.POST,
                objectKey = "tmp/${UUID.randomUUID()}/image.jpg",
                status = AttachmentStatus.TMP,
                originalFileName = "image.jpg",
                contentType = "image/jpeg",
                fileSize = 1024L,
            ),
        ).id!!

    companion object {
        private const val DRAFTS_PATH = "/api/posts/drafts"
    }
}
