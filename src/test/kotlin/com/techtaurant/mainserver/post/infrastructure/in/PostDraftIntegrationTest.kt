package com.techtaurant.mainserver.post.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.base.awaitRequestWaitingForThisTransaction
import com.techtaurant.mainserver.base.awaitRequestsWaitingForLock
import com.techtaurant.mainserver.jooq.tables.Attachments.Companion.ATTACHMENTS
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import com.techtaurant.mainserver.jooq.tables.PostCoauthors.Companion.POST_COAUTHORS
import com.techtaurant.mainserver.jooq.tables.PostDraftSettings.Companion.POST_DRAFT_SETTINGS
import com.techtaurant.mainserver.jooq.tables.PostTags.Companion.POST_TAGS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.SeriesPosts.Companion.SERIES_POSTS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.organization.userSummaryBodyOf
import com.techtaurant.mainserver.post.application.ExpiredDraftCleanupService
import com.techtaurant.mainserver.post.application.PostDraftWriteService
import com.techtaurant.mainserver.post.application.PostWriteService
import com.techtaurant.mainserver.post.application.TemporaryContentCleanupScheduler
import com.techtaurant.mainserver.post.dto.SavePostDraftRequest
import com.techtaurant.mainserver.post.dto.UpdatePostRequest
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.http.Method
import io.restassured.path.json.JsonPath
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.InstanceOfAssertFactories.LIST
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.support.TransactionTemplate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("방을 만들지 않는 임시 저장 통합 테스트")
class PostDraftIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var userFollowRepository: UserFollowRepository

    @Autowired private lateinit var organizationRepository: OrganizationRepository

    @Autowired private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired private lateinit var postRepository: PostRepository

    @Autowired private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired private lateinit var attachmentRepository: AttachmentRepository

    @Autowired private lateinit var seriesRepository: SeriesRepository

    @Autowired private lateinit var seriesPostRepository: SeriesPostRepository

    @Autowired private lateinit var expiredDraftCleanupService: ExpiredDraftCleanupService

    @Autowired private lateinit var temporaryContentCleanupScheduler: TemporaryContentCleanupScheduler

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var dsl: DSLContext

    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired private lateinit var transactionTemplate: TransactionTemplate

    @Autowired private lateinit var postWriteService: PostWriteService

    @Autowired private lateinit var postDraftWriteService: PostDraftWriteService

    @MockitoBean private lateinit var s3StorageService: S3StorageService

    private val deletedObjectKeys = mutableListOf<String>()

    @Autowired private lateinit var sqlStatementCounter: SqlStatementCounter

    private lateinit var author: User

    @BeforeEach
    fun saveAuthor() {
        author = userRepository.saveTestUser()
    }

    @BeforeEach
    fun stubS3() {
        doReturn(true).`when`(s3StorageService).exists(anyString())
        doReturn("https://example.com/image.jpg").`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
        doAnswer { invocation ->
            deletedObjectKeys += invocation.getArgument<List<String>>(0)
            emptyList<String>()
        }.`when`(s3StorageService).deleteObjects(anyList())
    }

    @Test
    @DisplayName("임시 저장 요청의 기본값이 있는 여덟 필드는 API 문서에서 생략할 수 있다")
    fun getApiDocs_draftFieldsWithDefaults_areOptional() {
        // Given
        val fields = listOf("title", "subtitle", "content", "categoryPath", "tags", "coauthorIds", "publishStatus", "attachmentIds")

        // When
        val schema = apiSchemas().path("SavePostDraftRequest")

        // Then
        assertThat(schema.path("properties").fieldNames().asSequence().toList()).containsAll(fields)
        assertThat(schema.path("required").map { it.asText() }).doesNotContainAnyElementsOf(fields)
    }

    @Test
    @DisplayName("임시 저장 API 문서는 새 시리즈 이름의 공백 처리와 길이 기준을 설명하고 입력 원문 길이는 제한하지 않는다")
    fun getApiDocs_draftNewSeriesTitle_describesTrimmingWithoutMaxLength() {
        // When
        val title = apiSchemas().at("/SavePostDraftRequest/properties/newSeriesTitle")

        // Then
        assertThat(title.has("maxLength")).isFalse()
        assertThat(title.path("description").asText()).contains("앞뒤 공백을 뺀 최대 40자", "빈 이름은 null")
    }

    @Test
    @DisplayName("API 문서에서 임시 저장 글의 발행 범위는 공개와 비공개만 선택할 수 있다")
    fun getApiDocs_draftPublishStatus_excludesDraft() {
        // When
        val statuses = apiSchemas().at("/SavePostDraftRequest/properties/publishStatus/enum")

        // Then
        assertThat(statuses.map { it.asText() }).containsExactlyInAnyOrder("PUBLISHED", "PRIVATE")
    }

    @Test
    @DisplayName("공용 글 상태와 글 생성·수정·상세 API 문서에는 임시 저장 상태도 남아 있다")
    fun getApiDocs_otherPostStatuses_keepDraft() {
        // Given
        val statuses = listOf("DRAFT", "PUBLISHED", "PRIVATE")

        // When
        val schemas = apiSchemas()

        // Then
        assertThat(PostStatusEnum.entries.map { it.name }).containsExactlyInAnyOrderElementsOf(statuses)
        listOf("CreatePostRequest", "UpdatePostRequest", "PostDetailResponse").forEach { name ->
            val documented = schemas.at("/$name/properties/status/enum").map { it.asText() }
            assertThat(documented).`as`(name).containsExactlyInAnyOrderElementsOf(statuses)
        }
    }

    private fun apiSchemas() =
        jacksonObjectMapper().readTree(request(Method.GET, "/v3/api-docs", null).then().statusCode(200).extract().asString())
            .at("/components/schemas")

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
    @DisplayName("설정이 든 임시 저장 글에 본문만 보내 바꾸면 나머지 칸이 모두 빈 값이 된다")
    fun replaceDraft_contentOnly_clearsOtherFields() {
        // Given
        val thumbnailId = saveTmpAttachment()
        val postId =
            createDraft(
                mapOf(
                    "title" to "제목",
                    "subtitle" to "부제",
                    "organizationId" to UUID.randomUUID(),
                    "categoryPath" to "PostgreSQL",
                    "tags" to listOf("PostgreSQL"),
                    "coauthorIds" to listOf(UUID.randomUUID()),
                    "newSeriesTitle" to "인덱스 깊이 읽기",
                    "publishStatus" to PostStatusEnum.PRIVATE,
                    "thumbnailAttachmentId" to thumbnailId,
                ),
            )
        assertThat(settingsOf(postId)).containsEntry("publish_status", "PRIVATE").containsEntry("new_series_title", "인덱스 깊이 읽기")
        assertThat(dsl.fetchValue(POSTS.THUMBNAIL_IMAGE, POSTS.ID.eq(postId))).isEqualTo(thumbnailId)

        // When
        val response = replaceDraft(postId, mapOf("content" to "본문"))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<String>("data.id")).isEqualTo(postId.toString())
        assertThat(response.path<String>("data.updatedAt")).isNotNull()
        val post = dsl.selectFrom(POSTS).where(POSTS.ID.eq(postId)).fetchSingle()
        assertThat(listOf(post.title, post.subtitle, post.content, post.thumbnailImage, post.status))
            .containsExactly("", null, "본문", null, PostStatusEnum.DRAFT)
        assertThat(settingsOf(postId)).containsAllEntriesOf(
            mapOf(
                "organization_id" to null,
                "category_path" to "",
                "tag_names" to emptyList<String>(),
                "coauthor_ids" to emptyList<String>(),
                "series_id" to null,
                "new_series_title" to null,
                "publish_status" to "PUBLISHED",
            ),
        )
    }

    @Test
    @DisplayName("설정이 든 임시 저장 글을 다른 조직과 다른 설정으로 바꾸면 설정이 새 값으로 바뀐다")
    fun replaceDraft_otherSettings_replacesSettings() {
        // Given
        val postId =
            createDraft(
                mapOf(
                    "organizationId" to UUID.randomUUID(),
                    "categoryPath" to "PostgreSQL",
                    "tags" to listOf("PostgreSQL"),
                    "coauthorIds" to listOf(UUID.randomUUID()),
                    "newSeriesTitle" to "인덱스 깊이 읽기",
                ),
            )
        val (organizationId, coauthorId, seriesId) = List(3) { UUID.randomUUID() }
        val thumbnailId = saveTmpAttachment()

        // When
        val response =
            replaceDraft(
                postId,
                mapOf(
                    "organizationId" to organizationId,
                    "categoryPath" to "Kotlin/",
                    "tags" to listOf("Kotlin", "Spring"),
                    "coauthorIds" to listOf(coauthorId),
                    "seriesId" to seriesId,
                    "publishStatus" to PostStatusEnum.PRIVATE,
                    "thumbnailAttachmentId" to thumbnailId,
                ),
            )

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValue(POSTS.THUMBNAIL_IMAGE, POSTS.ID.eq(postId))).isEqualTo(thumbnailId)
        assertThat(settingsOf(postId)).containsAllEntriesOf(
            mapOf(
                "organization_id" to organizationId.toString(),
                "category_path" to "Kotlin/",
                "tag_names" to listOf("Kotlin", "Spring"),
                "coauthor_ids" to listOf(coauthorId.toString()),
                "series_id" to seriesId.toString(),
                "new_series_title" to null,
                "publish_status" to "PRIVATE",
            ),
        )
    }

    @Test
    @DisplayName("발행한 글, 비공개 글, 내가 공동 저자인 남의 임시 저장 글, 지운 임시 저장 글을 바꾸면 404를 받고 글은 그대로다")
    fun replaceDraft_notMyDraft_returnsNotFoundWithoutChange() {
        // Given
        val othersDraftId = savePost(PostStatusEnum.DRAFT, userRepository.saveTestUser())
        postCoauthorRepository.saveCoauthors(othersDraftId, listOf(author.id!!))
        val deletedDraftId = savePost(PostStatusEnum.DRAFT)
        request(Method.DELETE, "/api/posts/$deletedDraftId", null)
        val postIds = listOf(savePost(PostStatusEnum.PUBLISHED), savePost(PostStatusEnum.PRIVATE), othersDraftId, deletedDraftId)
        val postsBefore = dsl.selectFrom(POSTS).orderBy(POSTS.ID).fetch()

        // When
        val errors = postIds.map { postId -> errorOf(replaceDraft(postId, mapOf("content" to "옛 탭의 자동 저장"))) }

        // Then
        assertThat(errors).hasSize(4).containsOnly(404 to 2001)
        assertThat(dsl.selectFrom(POSTS).orderBy(POSTS.ID).fetch()).isEqualTo(postsBefore)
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
    @DisplayName("길이나 개수를 넘기거나 함께 보낼 수 없는 값을 보내면 새로 저장할 때도 바꿀 때도 400을 받는다")
    fun createDraftAndReplaceDraft_invalidFields_returnBadRequest() {
        // Given
        val draftId = savePost(PostStatusEnum.DRAFT)
        val invalidBodies =
            listOf(
                mapOf("title" to "가".repeat(201)),
                mapOf("subtitle" to "가".repeat(201)),
                mapOf("categoryPath" to "가".repeat(501)),
                mapOf("tags" to List(11) { "태그$it" }),
                mapOf("tags" to listOf("가".repeat(51))),
                mapOf("coauthorIds" to List(11) { UUID.randomUUID() }),
                mapOf("newSeriesTitle" to "가".repeat(41)),
                mapOf("newSeriesTitle" to " ${"😀".repeat(41)} "),
                mapOf("seriesId" to UUID.randomUUID(), "newSeriesTitle" to "인덱스 깊이 읽기"),
                mapOf("publishStatus" to PostStatusEnum.DRAFT),
            )

        // When
        val errors =
            invalidBodies.associateWith { body ->
                listOf(request(Method.POST, DRAFTS_PATH, body), replaceDraft(draftId, body)).map(::errorOf)
            }

        // Then
        assertThat(errors).allSatisfy { _, errorsOfBody -> assertThat(errorsOfBody).containsOnly(400 to 400) }
        assertThat(dsl.fetchCount(POSTS)).isOne()
    }

    @Test
    @DisplayName("새로 저장하거나 바꿀 때 새 시리즈 이름은 이모지도 한 자로 세어 40자까지 저장하고, 넘으면 400을 받는다")
    fun createDraft_newSeriesTitleLength_allowsUpTo40Characters() {
        // Given
        val longestTitle = "😀".repeat(40)
        val draftId = createDraft(mapOf("newSeriesTitle" to "이전 시리즈"))

        // When
        val postId = createDraft(mapOf("newSeriesTitle" to longestTitle))
        val replacement = replaceDraft(draftId, mapOf("newSeriesTitle" to longestTitle))
        val tooLongTitleResponse = request(Method.POST, DRAFTS_PATH, mapOf("newSeriesTitle" to "😀".repeat(41)))

        // Then
        assertThat(replacement.statusCode).isEqualTo(200)
        assertThat(settingsOf(draftId)).containsEntry("new_series_title", longestTitle)
        assertThat(settingsOf(postId)).containsEntry("new_series_title", longestTitle)
        assertThat(errorOf(tooLongTitleResponse)).isEqualTo(400 to 400)
    }

    @ParameterizedTest
    @EnumSource(Method::class, names = ["POST", "PUT"])
    @DisplayName("새 시리즈 이름은 앞뒤 공백을 뺀 뒤 이모지를 포함해 40자까지 저장한다")
    fun saveDraft_paddedMaxLengthSeriesTitle_savesTrimmedTitle(method: Method) {
        // Given
        val title = "😀".repeat(37) + "가 나"
        val body = mapOf("newSeriesTitle" to "  $title\t")
        val path = if (method == Method.POST) DRAFTS_PATH else "$DRAFTS_PATH/${createDraft(emptyMap())}"

        // When
        val response = request(method, path, body)

        // Then
        assertThat(response.statusCode).isEqualTo(if (method == Method.POST) 201 else 200)
        assertThat(settingsOf(UUID.fromString(response.path("data.id")))).containsEntry("new_series_title", title)
    }

    @ParameterizedTest
    @CsvSource("'',", "'   ',", "'  인덱스 깊이 읽기  ', 인덱스 깊이 읽기")
    @DisplayName("새로 저장하거나 바꿀 때 시리즈 이름의 앞뒤 공백을 빼고 빈 이름은 남기지 않는다")
    fun createDraftAndReplaceDraft_seriesTitleWithWhitespace_savesTrimmedTitleOrNull(
        input: String,
        expected: String?,
    ) {
        // Given
        val previousId = createDraft(mapOf("newSeriesTitle" to "이전 시리즈"))
        val body = mapOf("newSeriesTitle" to input)

        // When
        val createdId = createDraft(body)
        val response = replaceDraft(previousId, body)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        listOf(createdId, previousId).forEach { id ->
            assertThat(settingsOf(id)).containsEntry("new_series_title", expected)
        }
    }

    @ParameterizedTest
    @CsvSource("POST, ''", "POST, '   '", "PUT, ''", "PUT, '   '")
    @DisplayName("기존 시리즈를 고르고 새 이름을 비워 임시 저장하면 고른 시리즈 ID만 남는다")
    fun saveDraft_seriesIdWithBlankNewSeriesTitle_keepsOnlySeriesId(
        method: Method,
        input: String,
    ) {
        // Given
        val seriesId = saveSeries(author)
        val draftId = if (method == Method.PUT) createDraft(mapOf("newSeriesTitle" to "이전 시리즈")) else null
        val path = if (draftId == null) DRAFTS_PATH else "$DRAFTS_PATH/$draftId"
        val body = mapOf("seriesId" to seriesId, "newSeriesTitle" to input)

        // When
        val response = request(method, path, body)

        // Then
        assertThat(response.statusCode).isEqualTo(if (method == Method.POST) 201 else 200)
        assertThat(settingsOf(draftId ?: UUID.fromString(response.path("data.id"))))
            .containsEntry("series_id", seriesId.toString())
            .containsEntry("new_series_title", null)
    }

    @ParameterizedTest
    @EnumSource(Method::class, names = ["POST", "PUT"])
    @DisplayName("대표 이미지를 찾지 못하면 글과 발행 설정과 본문 첨부는 저장 전과 같다")
    fun saveDraft_missingThumbnail_rollsBackPostSettingsAndAttachments(method: Method) {
        // Given
        val path =
            if (method == Method.POST) {
                DRAFTS_PATH
            } else {
                val original = mapOf("title" to "원래 글", "newSeriesTitle" to "원래 시리즈", "thumbnailAttachmentId" to saveTmpAttachment())
                "$DRAFTS_PATH/${createDraft(original)}"
            }
        val imageId = saveTmpAttachment()
        val body =
            mapOf(
                "title" to "새 제목",
                "content" to "![그림]($imageId)",
                "attachmentIds" to listOf(imageId),
                "thumbnailAttachmentId" to UUID.randomUUID(),
                "publishStatus" to PostStatusEnum.PRIVATE,
            )
        val before = draftRows()

        // When
        val response = request(method, path, body)

        // Then
        assertThat(errorOf(response)).isEqualTo(404 to 404)
        assertThat(draftRows()).isEqualTo(before)
    }

    @ParameterizedTest
    @CsvSource("PUT, PUBLISHED", "PUT, PRIVATE", "PATCH, PUBLISHED", "PATCH, PRIVATE")
    @DisplayName("발행이 끝나기를 기다린 임시 저장 요청은 거절되고 글과 공개 범위, 첨부, 설정은 그대로다")
    fun saveDraft_whilePublishing_rejectsLateSaveWithoutChange(
        method: Method,
        status: PostStatusEnum,
    ) {
        // Given
        val imageId = saveTmpAttachment()
        val postId =
            createDraft(
                mapOf(
                    "title" to "발행할 글",
                    "content" to "![그림]($imageId)",
                    "attachmentIds" to listOf(imageId),
                    "thumbnailAttachmentId" to saveTmpAttachment(),
                ),
            )
        val lateImageId = saveTmpAttachment()
        val body =
            mapOf(
                "title" to "이전 제목",
                "content" to "이전 본문 ![그림]($lateImageId)",
                "attachmentIds" to listOf(lateImageId),
                "thumbnailAttachmentId" to saveTmpAttachment(),
            )

        // When
        val (publishedRows, pending) =
            transactionTemplate.execute {
                postWriteService.updatePost(postId, UpdatePostRequest(status = status), author.id!!)
                assertThat(dsl.fetchValue(POSTS.STATUS, POSTS.ID.eq(postId))).isEqualTo(status)
                draftRows() to
                    waitingRequest {
                        if (method == Method.PUT) {
                            replaceDraft(postId, body)
                        } else {
                            request(method, "/api/posts/$postId", body + ("status" to PostStatusEnum.DRAFT))
                        }
                    }
            }!!

        // Then
        assertThat(errorOf(pending.get(10, TimeUnit.SECONDS))).isEqualTo(if (method == Method.PUT) 404 to 2001 else 409 to 2016)
        assertThat(draftRows()).isEqualTo(publishedRows)
    }

    @Test
    @DisplayName("임시 저장이 먼저 글을 잠그면 발행 요청은 저장이 끝난 뒤 바뀐 글을 발행한다")
    fun updatePost_whileReplacingDraft_publishesSavedContent() {
        // Given
        val postId = createDraft(mapOf("title" to "첫 제목", "content" to "첫 본문"))
        val replacement = SavePostDraftRequest(title = "새 제목", content = "새 본문")

        // When
        val pending =
            transactionTemplate.execute {
                postDraftWriteService.replaceDraft(postId, replacement, author.id!!)
                waitingRequest { publishWithStatusOnly(postId, PostStatusEnum.PUBLISHED) }
            }!!

        // Then
        assertThat(pending.get(10, TimeUnit.SECONDS).statusCode).isEqualTo(200)
        val post = dsl.selectFrom(POSTS).where(POSTS.ID.eq(postId)).fetchSingle()
        assertThat(
            listOf(post.status, post.title, post.content),
        ).containsExactly(PostStatusEnum.PUBLISHED, replacement.title, replacement.content)
    }

    @ParameterizedTest
    @EnumSource(PostStatusEnum::class)
    @DisplayName("글을 참조하는 트랜잭션이 끝나기 전에도 임시 저장 글을 고치거나 발행할 수 있다")
    fun updatePost_postHeldForKeyShare_completesWithoutWaiting(status: PostStatusEnum) {
        // Given
        val postId = createDraft(mapOf("title" to "제목", "content" to "본문"))

        // When
        val (pending, completed) =
            transactionTemplate.execute {
                jdbcTemplate.queryForList("SELECT id FROM posts WHERE id = ? FOR KEY SHARE", postId)
                val body = mapOf("title" to "고친 제목", "status" to status)
                val edit = CompletableFuture.supplyAsync { request(Method.PATCH, "/api/posts/$postId", body) }
                jdbcTemplate.awaitRequestWaitingForThisTransaction(edit)
                edit to edit.isDone
            }!!

        // Then
        assertThat(pending.get(10, TimeUnit.SECONDS).statusCode).isEqualTo(200)
        assertThat(completed).isTrue()
        assertThat(dsl.fetchValue(POSTS.STATUS, POSTS.ID.eq(postId))).isEqualTo(status)
    }

    @ParameterizedTest
    @CsvSource(
        "BATCH, PUT, DRAFT",
        "BATCH, PATCH, DRAFT",
        "BATCH, PATCH, PUBLISHED",
        "BATCH, PATCH, PRIVATE",
        "LIST, PUT, DRAFT",
        "LIST, PATCH, DRAFT",
        "LIST, PATCH, PUBLISHED",
        "LIST, PATCH, PRIVATE",
    )
    @DisplayName("만료 정리가 저장이나 발행을 기다렸다면 먼저 저장하거나 발행한 글과 첨부를 그대로 둔다")
    fun deleteExpiredDrafts_whileSavingOrPublishing_keepsPostAndAttachments(
        cleanup: String,
        method: Method,
        status: PostStatusEnum,
    ) {
        // Given
        val imageId = saveTmpAttachment()
        val thumbnailId = saveTmpAttachment()
        val content = "![그림]($imageId)"
        val postId = saveDraftInOrder(content to listOf(imageId), thumbnailId = thumbnailId)
        val expiredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(15)
        dsl.update(POSTS).set(POSTS.UPDATED_AT_UTC, expiredAt).where(POSTS.ID.eq(postId)).execute()

        // When
        val (savedRows, pending) =
            transactionTemplate.execute {
                if (method == Method.PUT) {
                    val body =
                        SavePostDraftRequest(
                            title = "새 제목",
                            content = content,
                            attachmentIds = listOf(imageId),
                            thumbnailAttachmentId = thumbnailId,
                        )
                    postDraftWriteService.replaceDraft(postId, body, author.id!!)
                } else {
                    postWriteService.updatePost(postId, UpdatePostRequest(title = "새 제목", status = status), author.id!!)
                }
                assertThat(dsl.fetchValue(POSTS.STATUS, POSTS.ID.eq(postId))).isEqualTo(status)
                val saved = draftRows()
                val task = startCleanup(cleanup)
                jdbcTemplate.awaitRequestWaitingForThisTransaction(task)
                assertThat(task.isDone).isFalse()
                saved to task
            }!!

        // Then
        pending.get(10, TimeUnit.SECONDS)
        assertThat(draftRows()).isEqualTo(savedRows)
        val expectedStatus = if (status == PostStatusEnum.DRAFT) AttachmentStatus.TMP else AttachmentStatus.CONFIRMED
        assertThat(statusesOfAttachmentsOwnedBy(postId)).isEqualTo(listOf(imageId, thumbnailId).associateWith { expectedStatus })
        assertThat(deletedObjectKeys).isEmpty()
    }

    @Test
    @DisplayName("만료 정리는 글을 작은 ID부터 모두 잠근 뒤 첨부를 정리한다")
    fun deleteExpiredDrafts_blockedOnHigherId_locksLowerIdFirst() {
        // Given
        val imageId = saveTmpAttachment()
        val attached = saveDraftInOrder("![그림]($imageId)" to listOf(imageId))
        val (lower, higher) = listOf(attached, createDraft(emptyMap())).sortedBy { it.toString() }
        val expiredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(15)
        listOf(higher, lower).forEach { id ->
            dsl.update(POSTS).set(POSTS.UPDATED_AT_UTC, expiredAt).where(POSTS.ID.eq(id)).execute()
        }

        // When
        val (pending, unlockedPosts, unlockedImages) =
            transactionTemplate.execute {
                jdbcTemplate.queryForList("SELECT id FROM posts WHERE id = ? FOR UPDATE", higher)
                val task = CompletableFuture.supplyAsync { expiredDraftCleanupService.deleteExpiredDrafts(100, null) }
                jdbcTemplate.awaitRequestWaitingForThisTransaction(task)
                assertThat(task.isDone).isFalse()
                val posts = jdbcTemplate.queryForList("SELECT id FROM posts WHERE id = ? FOR KEY SHARE SKIP LOCKED", lower)
                val images = jdbcTemplate.queryForList("SELECT id FROM attachments WHERE id = ? FOR UPDATE SKIP LOCKED", imageId)
                Triple(task, posts, images)
            }!!

        // Then
        assertThat(pending.get(10, TimeUnit.SECONDS)).isEqualTo(2)
        assertThat(unlockedImages).hasSize(1)
        assertThat(unlockedPosts).isEmpty()
    }

    @Test
    @DisplayName("회사 계정을 삭제할 때 큰 ID의 글을 먼저 저장해도 작은 ID의 글부터 잠근다")
    fun deleteCompany_blockedOnHigherId_locksLowerIdFirst() {
        // Given
        author = userRepository.save(author.apply { role = UserRole.COMPANY })
        val admin = userRepository.save(userRepository.saveTestUser().apply { role = UserRole.ADMIN })
        val lower = UUID(0, 1)
        val higher = UUID(0, 2)
        listOf(higher, lower).forEach { postId ->
            val draft = Post(title = "글", content = "본문", author = author, status = PostStatusEnum.DRAFT)
            postRepository.save(draft.apply { id = postId })
        }

        // When
        val (deletion, unlockedPosts) =
            transactionTemplate.execute {
                jdbcTemplate.queryForList("SELECT id FROM posts WHERE id = ? FOR UPDATE", higher)
                val delete = waitingRequest { request(Method.DELETE, "/admin/companies/${author.id}", null, admin) }
                delete to jdbcTemplate.queryForList("SELECT id FROM posts WHERE id = ? FOR KEY SHARE SKIP LOCKED", lower)
            }!!

        // Then
        assertThat(deletion.get(10, TimeUnit.SECONDS).statusCode).isEqualTo(204)
        assertThat(unlockedPosts).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(strings = ["BATCH", "LIST"])
    @ExtendWith(OutputCaptureExtension::class)
    @DisplayName("회사 계정 삭제와 회사의 만료 임시 저장 글 정리가 겹쳐도 둘 다 성공하고 글과 첨부가 사라진다")
    fun deleteCompany_whileCleaningOwnExpiredDraft_bothSucceed(
        cleanup: String,
        output: CapturedOutput,
    ) {
        // Given
        author = userRepository.save(author.apply { role = UserRole.COMPANY })
        val admin = userRepository.save(userRepository.saveTestUser().apply { role = UserRole.ADMIN })
        val imageId = saveTmpAttachment()
        val postId = saveDraftInOrder("![그림]($imageId)" to listOf(imageId))
        val expiredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(15)
        dsl.update(POSTS).set(POSTS.UPDATED_AT_UTC, expiredAt).where(POSTS.ID.eq(postId)).execute()

        // When
        val (deletion, cleaning) =
            transactionTemplate.execute {
                jdbcTemplate.queryForList("SELECT id FROM attachments WHERE id = ? FOR UPDATE", imageId)
                val delete = waitingRequest { request(Method.DELETE, "/admin/companies/${author.id}", null, admin) }
                val task = startCleanup(cleanup)
                jdbcTemplate.awaitRequestsWaitingForLock(listOf(delete, task))
                assertThat(task.isDone).isFalse()
                delete to task
            }!!

        // Then
        CompletableFuture.allOf(deletion, cleaning).get(15, TimeUnit.SECONDS)
        assertThat(deletion.get().statusCode).isEqualTo(204)
        // 목록 조회는 만료 정리에 실패해도 오류를 기록하고 200을 반환한다.
        assertThat(output.all).doesNotContain("Failed to delete expired drafts", "deadlock detected")
        assertThat(userRepository.existsById(author.id!!)).isFalse()
        assertThat(postRepository.existsById(postId)).isFalse()
        assertThat(attachmentRepository.existsById(imageId)).isFalse()
        assertThat(dsl.fetchCount(POST_DRAFT_SETTINGS)).isZero()
    }

    private fun startCleanup(cleanup: String): CompletableFuture<Void> =
        CompletableFuture.runAsync {
            if (cleanup == "BATCH") {
                temporaryContentCleanupScheduler.deleteExpiredTemporaryContent()
            } else {
                assertThat(request(Method.GET, DRAFTS_PATH, null).statusCode).isEqualTo(200)
            }
        }

    private fun waitingRequest(send: () -> Response): CompletableFuture<Response> =
        CompletableFuture.supplyAsync { send() }.also {
            jdbcTemplate.awaitRequestWaitingForThisTransaction(it)
            assertThat(it.isDone).isFalse()
        }

    private fun draftRows(): List<String> =
        listOf(
            dsl.selectFrom(POSTS).orderBy(POSTS.ID).fetch().formatJSON(),
            dsl.selectFrom(POST_DRAFT_SETTINGS).orderBy(POST_DRAFT_SETTINGS.POST_ID).fetch().formatJSON(),
            dsl.selectFrom(ATTACHMENTS).orderBy(ATTACHMENTS.ID).fetch().formatJSON(),
        )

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
    @DisplayName("임시 저장 글을 바꾸며 새 이미지를 넣으면 새 이미지가 이 글에 묶이고, 본문에 남은 이미지는 목록에서 빠져도 묶인 채로 남는다")
    fun replaceDraft_newTmpImageInContent_claimsNewAndKeepsExistingImages() {
        // Given
        val (resentImageId, omittedImageId, newImageId) = List(3) { saveTmpAttachment() }
        val existingImageIds = listOf(resentImageId, omittedImageId)
        val postId = createDraft(mapOf("content" to "$existingImageIds", "attachmentIds" to existingImageIds))
        val imageIds = existingImageIds + newImageId

        // When
        val response = replaceDraft(postId, mapOf("content" to "$imageIds", "attachmentIds" to listOf(resentImageId, newImageId)))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(attachmentRepository.findAllById(imageIds)).hasSize(3).allSatisfy { attachment ->
            assertThat(attachment.referenceId).isEqualTo(postId)
            assertThat(attachment.status).isEqualTo(AttachmentStatus.TMP)
            assertThat(attachment.objectKey).startsWith("tmp/")
        }
    }

    @Test
    @DisplayName("발행했던 글을 임시 저장으로 돌려 이미지를 뺀 뒤 상태만 보내 다시 발행하면 빠진 이미지만 지워지고 본문 이미지와 썸네일은 남는다")
    fun updatePost_republishDraftWithRemovedImage_deletesOnlyRemovedImage() {
        // Given
        val draft =
            saveDraftWithRemovedImage(AttachmentStatus.CONFIRMED) { body ->
                val postId = createdIdOf(request(Method.POST, "/api/posts", body))
                // 예전에 임시 저장으로 되돌린 발행 글은 API가 되돌리기를 막아도 DB에 남아 있으므로 그 상태를 직접 만든다.
                dsl.update(POSTS).set(POSTS.STATUS, PostStatusEnum.DRAFT).where(POSTS.ID.eq(postId)).execute()
                postId
            }

        // When
        val response = publishWithStatusOnly(draft.postId, PostStatusEnum.PUBLISHED)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertOnlyRemovedImageDeleted(draft)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(PostStatusEnum::class, names = ["PUBLISHED", "PRIVATE"])
    @DisplayName("이미지를 뺀 임시 저장 글을 상태만 보내 발행하면 본문 이미지와 썸네일이 확정되어 주소가 나오고 빠진 이미지만 지워진다")
    fun updatePost_publishDraftWithStatusOnly_confirmsRemainingImages(status: PostStatusEnum) {
        // Given
        val draft = saveDraftWithRemovedImage(AttachmentStatus.TMP, ::createDraft)

        // When
        val response = publishWithStatusOnly(draft.postId, status)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertOnlyRemovedImageDeleted(draft)
    }

    @Test
    @DisplayName("다른 글의 이미지, 아무 글에도 묶이지 않은 이미지, 없는 이미지의 ID가 본문에 있어도 발행되고 이 글의 이미지만 확정된다")
    fun updatePost_publishDraftWithForeignImageIds_confirmsOnlyOwnImage() {
        // Given
        val (ownImageId, otherPostImageId, unclaimedImageId) = List(3) { saveTmpAttachment() }
        attachmentRepository.updateReferenceIdByIds(savePost(PostStatusEnum.DRAFT, userRepository.saveTestUser()), listOf(otherPostImageId))
        val foreignImages = ATTACHMENTS.ID.`in`(otherPostImageId, unclaimedImageId)
        val foreignImagesBefore = dsl.selectFrom(ATTACHMENTS).where(foreignImages).orderBy(ATTACHMENTS.ID).fetch()
        val content = "${listOf(ownImageId, otherPostImageId, unclaimedImageId, UUID.randomUUID())}"
        val postId = createDraft(mapOf("title" to "제목", "content" to content, "attachmentIds" to listOf(ownImageId)))

        // When
        val response = publishWithStatusOnly(postId, PostStatusEnum.PUBLISHED)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(statusesOfAttachmentsOwnedBy(postId)).isEqualTo(mapOf(ownImageId to AttachmentStatus.CONFIRMED))
        assertThat(dsl.selectFrom(ATTACHMENTS).where(foreignImages).orderBy(ATTACHMENTS.ID).fetch()).isEqualTo(foreignImagesBefore)
        assertThat(deletedObjectKeys).isEmpty()
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["```\n![로고](%s)\n```", "`![로고](%s)`", "%s"])
    @DisplayName("본문 이미지를 빼고 그 ID를 글자로만 남긴 임시 저장 글을 발행하면 뺀 이미지는 확정되지도 지워지지도 않고 주소도 나오지 않는다")
    fun updatePost_publishDraftWithImageLeftAsText_keepsRemovedImageTmp(textFormat: String) {
        // Given
        val publishBodies =
            listOf(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE).flatMap { status ->
                listOf(mapOf("status" to status), mapOf("status" to status, "attachmentIds" to emptyList<UUID>()))
            }
        val removedImageIds = publishBodies.map { saveTmpAttachment() }
        val postIds = removedImageIds.map { saveDraftInOrder("![로고]($it)" to listOf(it), textFormat.format(it) to emptyList()) }

        // When
        val responses = postIds.zip(publishBodies) { postId, body -> request(Method.PATCH, "/api/posts/$postId", body) }

        // Then
        assertThat(responses.map { it.statusCode }).hasSize(4).containsOnly(200)
        postIds.zip(removedImageIds).forEach { (postId, imageId) -> assertImagesOf(postId, mapOf(imageId to AttachmentStatus.TMP)) }
    }

    @ParameterizedTest(name = "본문도 보냄: {0}")
    @ValueSource(booleans = [false, true])
    @DisplayName("이미지 목록 없이 임시 저장 글을 발행하면 마지막으로 저장한 본문 이미지와 썸네일만 확정된다")
    fun updatePost_publishDraftWithoutAttachmentIds_confirmsLastSavedImages(sendsContent: Boolean) {
        // Given
        val (keptImageId, removedImageId, thumbnailId) = List(3) { saveTmpAttachment() }
        val imageIds = listOf(keptImageId, removedImageId)
        val content = "![로고]($keptImageId) `![로고]($removedImageId)`"
        val postId = saveDraftInOrder("$imageIds" to imageIds, content to listOf(keptImageId), thumbnailId = thumbnailId)
        val contentBody = if (sendsContent) mapOf("content" to content) else emptyMap()

        // When
        val response = request(Method.PATCH, "/api/posts/$postId", contentBody + ("status" to PostStatusEnum.PUBLISHED))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertImagesOf(
            postId,
            mapOf(
                keptImageId to AttachmentStatus.CONFIRMED,
                removedImageId to AttachmentStatus.TMP,
                thumbnailId to AttachmentStatus.CONFIRMED,
            ),
        )
    }

    @Test
    @DisplayName("빈 이미지 목록을 보내 임시 저장 글을 발행하면 본문 이미지는 확정되지 않고 썸네일만 확정된다")
    fun updatePost_publishDraftWithEmptyAttachmentIds_confirmsOnlyThumbnail() {
        // Given
        val (imageId, thumbnailId) = List(2) { saveTmpAttachment() }
        val postId = saveDraftInOrder("![로고]($imageId)" to listOf(imageId), thumbnailId = thumbnailId)
        val body = mapOf("status" to PostStatusEnum.PUBLISHED, "attachmentIds" to emptyList<UUID>())

        // When
        val response = request(Method.PATCH, "/api/posts/$postId", body)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertImagesOf(postId, mapOf(imageId to AttachmentStatus.TMP, thumbnailId to AttachmentStatus.CONFIRMED))
    }

    @Test
    @DisplayName("뺐다가 다음 임시 저장에서 되돌린 이미지는 상태만 보내 발행해도 확정된다")
    fun updatePost_publishDraftWithRestoredImage_confirmsRestoredImage() {
        // Given
        val imageId = saveTmpAttachment()
        val withImage = "![로고]($imageId)" to listOf(imageId)
        val postId = saveDraftInOrder(withImage, "로고" to emptyList(), withImage)

        // When
        val response = publishWithStatusOnly(postId, PostStatusEnum.PUBLISHED)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertImagesOf(postId, mapOf(imageId to AttachmentStatus.CONFIRMED))
    }

    @Test
    @DisplayName("옛 방식으로 임시 저장한 글을 상태만 보내 발행하면 글에 묶인 본문 이미지와 썸네일이 확정된다")
    fun updatePost_publishLegacyDraftWithStatusOnly_confirmsClaimedImages() {
        // Given
        val (imageId, thumbnailId) = List(2) { saveTmpAttachment() }
        val body =
            mapOf(
                "title" to "제목",
                "content" to "![로고]($imageId)",
                "attachmentIds" to listOf(imageId),
                "thumbnailAttachmentId" to thumbnailId,
                "status" to PostStatusEnum.DRAFT,
            )
        val postId = createdIdOf(request(Method.POST, "/api/posts", body))

        // When
        val response = publishWithStatusOnly(postId, PostStatusEnum.PUBLISHED)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertImagesOf(postId, listOf(imageId, thumbnailId).associateWith { AttachmentStatus.CONFIRMED })
    }

    @Test
    @DisplayName("옛 방식으로 임시 저장한 글을 바꾸면 글에 붙은 조직, 카테고리, 태그, 공동 저자 연결은 비고 같은 값이 설정에 남는다")
    fun replaceDraft_legacyDraft_movesLinksToSettings() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val coauthor = userRepository.saveTestUser()
        listOf(author, coauthor).forEach { organizationMemberRepository.saveTestMember(organization, it, OrganizationRole.MEMBER) }
        userFollowRepository.save(UserFollow(author, coauthor))
        userFollowRepository.save(UserFollow(coauthor, author))
        val body =
            mapOf(
                "organizationId" to organization.id,
                "categoryPath" to "PostgreSQL",
                "tags" to listOf("PostgreSQL"),
                "coauthorIds" to listOf(coauthor.id),
            )
        val postId = createdIdOf(request(Method.POST, "/api/posts", body + ("status" to PostStatusEnum.DRAFT)))

        // When
        val response = replaceDraft(postId, body)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        val post = dsl.selectFrom(POSTS).where(POSTS.ID.eq(postId)).fetchSingle()
        assertThat(listOf(post.organizationId, post.categoryId)).containsOnlyNulls()
        assertThat(dsl.fetchCount(POST_TAGS)).isZero()
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(postId)).isEmpty()
        assertThat(settingsOf(postId))
            .containsEntry("organization_id", organization.id.toString())
            .containsEntry("category_path", "PostgreSQL")
            .containsEntry("tag_names", listOf("PostgreSQL"))
            .containsEntry("coauthor_ids", listOf(coauthor.id.toString()))
    }

    @Test
    @DisplayName("내 시리즈에 담긴 채 임시 저장으로 돌아온 글을 시리즈 없이 바꾸면 그 글만 시리즈에서 빠지고 다른 글은 남는다")
    fun replaceDraft_draftInMySeriesWithoutSeriesId_removesOnlyItFromSeries() {
        // Given
        val seriesId = saveSeries(author)
        val draftId = savePost(PostStatusEnum.DRAFT)
        val otherPostId = savePost(PostStatusEnum.PUBLISHED)
        listOf(draftId, otherPostId).forEach { postId -> seriesPostRepository.appendPost(seriesId, postId) }

        // When
        val response = replaceDraft(draftId, mapOf("content" to "본문"))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(seriesPostRepository.findSeriesIdsByPostId(draftId)).isEmpty()
        assertThat(seriesPostRepository.findPostIdsBySeriesId(seriesId)).containsExactly(otherPostId)
    }

    @Test
    @DisplayName("공동 저자의 개인 시리즈와 내가 멤버가 아닌 조직의 시리즈에 담긴 임시 저장 글을 바꾸면 연결이 모두 사라진다")
    fun replaceDraft_draftInSeriesICannotEdit_removesItFromSeries() {
        // Given
        val coauthor = userRepository.saveTestUser()
        val organizationId = organizationRepository.saveTestOrganization().id!!
        val draftId = savePost(PostStatusEnum.DRAFT)
        postCoauthorRepository.saveCoauthors(draftId, listOf(coauthor.id!!))
        listOf(saveSeries(coauthor), saveSeries(coauthor, organizationId))
            .forEach { seriesId -> seriesPostRepository.appendPost(seriesId, draftId) }

        // When
        val response = replaceDraft(draftId, mapOf("content" to "본문"))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(seriesPostRepository.findSeriesIdsByPostId(draftId)).isEmpty()
    }

    @Test
    @DisplayName("조직에 속한 옛 임시 저장 글을 그 조직을 떠난 작성자가 바꾸면 403을 받고 글과 연결, 발행 설정은 그대로다")
    fun replaceDraft_legacyOrganizationDraftByFormerMember_returnsForbiddenWithoutChange() {
        // Given
        val organizationId = saveJoinedOrganization()
        val legacyDraftBody =
            mapOf(
                "status" to PostStatusEnum.DRAFT,
                "title" to "제목",
                "subtitle" to "부제",
                "content" to "본문",
                "organizationId" to organizationId,
                "categoryPath" to "PostgreSQL",
                "tags" to listOf("PostgreSQL"),
                "thumbnailAttachmentId" to saveTmpAttachment(),
            )
        val postId = createdIdOf(request(Method.POST, "/api/posts", legacyDraftBody))
        val coauthor = userRepository.saveTestUser()
        postCoauthorRepository.saveCoauthors(postId, listOf(coauthor.id!!))
        seriesPostRepository.appendPost(saveSeries(coauthor, organizationId), postId)
        dsl.insertInto(POST_DRAFT_SETTINGS)
            .set(POST_DRAFT_SETTINGS.POST_ID, postId)
            .set(POST_DRAFT_SETTINGS.CATEGORY_PATH, "PostgreSQL")
            .set(POST_DRAFT_SETTINGS.NEW_SERIES_TITLE, "인덱스 깊이 읽기")
            .execute()
        organizationMemberRepository.deleteByOrganizationIdAndUserId(organizationId, author.id!!)
        val draftTables = listOf(POSTS, POST_TAGS, POST_COAUTHORS, SERIES_POSTS, POST_DRAFT_SETTINGS)
        val rowsBefore = draftTables.associateWith { table -> dsl.fetch(table) }
        assertThat(rowsBefore.values).allSatisfy { rows -> assertThat(rows).hasSize(1) }

        // When
        val response =
            replaceDraft(
                postId,
                mapOf(
                    "title" to "새 제목",
                    "subtitle" to "새 부제",
                    "content" to "새 본문",
                    "categoryPath" to "Kotlin",
                    "thumbnailAttachmentId" to saveTmpAttachment(),
                ),
            )

        // Then
        assertThat(errorOf(response)).isEqualTo(403 to 9009)
        assertThat(draftTables.associateWith { table -> dsl.fetch(table) }).isEqualTo(rowsBefore)
    }

    @Test
    @DisplayName("발행할 조직을 고른 임시 저장 글은 작성자가 그 조직을 떠난 뒤에도 바뀌고 고른 조직이 설정에 남는다")
    fun replaceDraft_selectedOrganizationByFormerMember_replacesDraftAndKeepsSelection() {
        // Given
        val organizationId = saveJoinedOrganization()
        val postId = createDraft(mapOf("title" to "제목", "organizationId" to organizationId, "categoryPath" to "PostgreSQL"))
        organizationMemberRepository.deleteByOrganizationIdAndUserId(organizationId, author.id!!)

        // When
        val response =
            replaceDraft(postId, mapOf("title" to "새 제목", "organizationId" to organizationId, "categoryPath" to "Kotlin"))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValue(POSTS.TITLE, POSTS.ID.eq(postId))).isEqualTo("새 제목")
        assertThat(settingsOf(postId))
            .containsEntry("organization_id", organizationId.toString())
            .containsEntry("category_path", "Kotlin")
    }

    @Test
    @DisplayName("옛 방식으로 임시 저장 글을 고치면 그 글의 발행 설정만 지워진다")
    fun updatePost_draftWithSettings_deletesOnlyItsSettings() {
        // Given
        val postId = createDraft(mapOf("tags" to listOf("PostgreSQL")))
        val otherDraftId = createDraft(mapOf("tags" to listOf("PostgreSQL")))

        // When
        val response =
            request(Method.PATCH, "/api/posts/$postId", mapOf("title" to "옛 화면에서 고친 제목", "status" to PostStatusEnum.DRAFT))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValues(POST_DRAFT_SETTINGS.POST_ID)).containsExactly(otherDraftId)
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
    @DisplayName("로그인하지 않으면 임시 저장도 바꾸기도 401을 받는다")
    fun createDraftAndReplaceDraft_withoutLogin_returnUnauthorized() {
        // When
        val errors =
            listOf(Method.POST to DRAFTS_PATH, Method.PUT to "$DRAFTS_PATH/${UUID.randomUUID()}")
                .map { (method, path) -> errorOf(request(method, path, emptyMap(), requester = null)) }

        // Then
        assertThat(errors).hasSize(2).containsOnly(401 to 3008)
    }

    @Test
    @DisplayName("임시 저장 글을 다시 열면 카테고리 끝의 /와 새 태그는 그대로 남고 새 시리즈 이름은 앞뒤 공백이 빠져 있다")
    fun getDraftDetail_newCategoryTagsAndSeriesTitle_returnsSettingsAsWritten() {
        // Given
        val settings =
            mapOf(
                "organizationId" to null,
                "categoryPath" to "PostgreSQL/성능/",
                "tags" to listOf("PostgreSQL", " #새 방 이름 "),
                "seriesId" to null,
                "newSeriesTitle" to "인덱스 깊이 읽기",
                "publishStatus" to "PRIVATE",
            )
        val postId = createDraft(settings + ("newSeriesTitle" to " 인덱스 깊이 읽기 "))

        // When
        val draftSettings = getDraftSettings(postId)

        // Then
        assertThat(draftSettings).containsAllEntriesOf(settings + ("coauthors" to emptyList<Any>()))
    }

    @Test
    @DisplayName("고른 조직에서 나가고 고른 시리즈를 지운 뒤 임시 저장 글을 다시 열어도 저장한 조직과 시리즈가 그대로 온다")
    fun getDraftDetail_leftOrganizationAndDeletedSeries_returnsSavedIds() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val seriesId = saveSeries(author, organization.id)
        val postId = createDraft(mapOf("organizationId" to organization.id, "seriesId" to seriesId))
        val removalStatusCodes =
            listOf("/api/series/$seriesId", "/api/organizations/${organization.id}/members/${author.id}")
                .map { path -> request(Method.DELETE, path, null).statusCode }
        assertThat(removalStatusCodes).containsOnly(204)

        // When
        val draftSettings = getDraftSettings(postId)

        // Then
        assertThat(draftSettings)
            .containsEntry("organizationId", organization.id.toString())
            .containsEntry("seriesId", seriesId.toString())
    }

    @Test
    @DisplayName("고른 공동 저자 셋 가운데 하나가 탈퇴한 뒤 임시 저장 글을 다시 열면 남은 둘만 고른 순서대로 온다")
    fun getDraftDetail_withdrawnCoauthor_returnsRemainingCoauthorsInSelectedOrder() {
        // Given
        val (secondCoauthor, withdrawnCoauthor) = List(2) { userRepository.saveTestUser() }
        val firstCoauthorWithoutImage = userRepository.save(userRepository.saveTestUser().apply { profileImageUrl = "" })
        val coauthorIds = listOf(firstCoauthorWithoutImage, withdrawnCoauthor, secondCoauthor).map { it.id }
        val postId = createDraft(mapOf("coauthorIds" to coauthorIds))
        userRepository.delete(withdrawnCoauthor)

        // When
        val draftSettings = getDraftSettings(postId)

        // Then
        val remainingCoauthors =
            listOf(userSummaryBodyOf(firstCoauthorWithoutImage) + ("profileImageUrl" to null), userSummaryBodyOf(secondCoauthor))
        assertThat(draftSettings).containsEntry("coauthors", remainingCoauthors)
    }

    @Test
    @DisplayName("공동 저자를 1명 고른 글과 10명 고른 글을 다시 열면 모두 돌아오고 SQL 수는 같다")
    fun getDraftDetail_moreCoauthors_executesSameStatementCount() {
        // Given
        val coauthorIds = List(10) { userRepository.saveTestUser().id.toString() }
        val coauthorIdsByPostId = listOf(coauthorIds.take(1), coauthorIds).associateBy { createDraft(mapOf("coauthorIds" to it)) }

        // When
        val draftSettingsByPostId = mutableMapOf<UUID, Map<String, Any?>?>()
        val statementCounts =
            coauthorIdsByPostId.keys.map { postId ->
                sqlStatementCounter.countStatements { draftSettingsByPostId[postId] = getDraftSettings(postId) }
            }

        // Then
        assertThat(coauthorIdsByPostId).allSatisfy { postId, selectedIds ->
            assertThat(
                draftSettingsByPostId[postId],
            ).extractingByKey("coauthors").asInstanceOf(LIST).extracting("id").isEqualTo(selectedIds)
        }
        assertThat(statementCounts.first()).isPositive()
        assertThat(statementCounts.distinct()).hasSize(1)
    }

    @Test
    @DisplayName("발행 설정이 없는 옛 임시 저장 글을 다시 열면 글에 연결된 조직, 카테고리, 태그, 공동 저자가 발행 설정으로 온다")
    fun getDraftDetail_legacyDraftWithoutSettings_returnsLinkedValues() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val legacyBody =
            mapOf(
                "organizationId" to organization.id,
                "categoryPath" to "PostgreSQL/성능",
                "tags" to listOf("PostgreSQL"),
                "status" to PostStatusEnum.DRAFT,
            )
        val postId = createdIdOf(request(Method.POST, "/api/posts", legacyBody))
        val coauthor = userRepository.saveTestUser()
        postCoauthorRepository.saveCoauthors(postId, listOf(coauthor.id!!))

        // When
        val draftSettings = getDraftSettings(postId)

        // Then
        assertThat(draftSettings).containsAllEntriesOf(
            mapOf(
                "organizationId" to organization.id.toString(),
                "categoryPath" to "PostgreSQL/성능",
                "tags" to listOf("PostgreSQL"),
                "coauthors" to listOf(userSummaryBodyOf(coauthor)),
                "seriesId" to null,
                "newSeriesTitle" to null,
                "publishStatus" to "PUBLISHED",
            ),
        )
    }

    @Test
    @DisplayName("옛 임시 저장 글의 공동 저자에게 사진이 없으면 글에는 기본 이미지가 오고 발행 설정에는 null이 온다")
    fun getDraftDetail_legacyDraftWithCoauthors_returnsLinkedAndSelectedCoauthors() {
        // Given
        val postId = savePost(PostStatusEnum.DRAFT)
        val withImage = userRepository.saveTestUser()
        val withoutImage = userRepository.save(userRepository.saveTestUser().apply { profileImageUrl = "" })
        postCoauthorRepository.saveCoauthors(postId, listOf(withImage.id!!, withoutImage.id!!))
        assertThat(dsl.fetchCount(POST_DRAFT_SETTINGS, POST_DRAFT_SETTINGS.POST_ID.eq(postId))).isZero()

        // When
        val response = request(Method.GET, "$DRAFTS_PATH/$postId", null)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<List<Map<String, Any?>>>("data.draftSettings.coauthors")).containsExactlyInAnyOrder(
            userSummaryBodyOf(withImage),
            userSummaryBodyOf(withoutImage) + ("profileImageUrl" to null),
        )
        assertThat(response.path<List<Map<String, Any?>>>("data.coauthors")).containsExactlyInAnyOrder(
            mapOf("id" to withImage.id.toString(), "name" to withImage.name, "profileImageUrl" to withImage.profileImageUrl),
            mapOf(
                "id" to withoutImage.id.toString(),
                "name" to withoutImage.name,
                "profileImageUrl" to "http://localhost:8080/static/images/user-thumbnail.png",
            ),
        )
    }

    @Test
    @DisplayName("임시 저장 글의 발행 설정에서만 고른 공동 저자는 글의 공동 저자 목록에 나오지 않는다")
    fun getDraftDetail_coauthorOnlyInDraftSettings_keepsLinkedCoauthorsEmpty() {
        // Given
        val coauthor = userRepository.saveTestUser()
        val postId = createDraft(mapOf("coauthorIds" to listOf(coauthor.id!!)))
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(postId)).isEmpty()

        // When
        val response = request(Method.GET, "$DRAFTS_PATH/$postId", null)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<List<Map<String, Any?>>>("data.draftSettings.coauthors")).containsExactly(userSummaryBodyOf(coauthor))
        assertThat(response.path<List<Map<String, Any?>>>("data.coauthors")).isEmpty()
    }

    @Test
    @DisplayName("카테고리와 태그가 없는 옛 임시 저장 글을 다시 열면 카테고리는 빈 글자, 태그는 빈 목록이다")
    fun getDraftDetail_legacyDraftWithoutCategoryAndTags_returnsEmptyValues() {
        // Given
        val postId = savePost(PostStatusEnum.DRAFT)

        // When
        val draftSettings = getDraftSettings(postId)

        // Then
        assertThat(draftSettings).containsEntry("categoryPath", "").containsEntry("tags", emptyList<String>())
    }

    @Test
    @DisplayName("발행한 글과 비공개 글을 작성자가 열거나 임시 저장 글을 공동 저자가 열면, 발행 설정을 저장한 글이든 옛 글이든 발행 설정은 null이다")
    fun getPostDetailAndGetDraftDetail_nonDraftPostOrCoauthor_returnNullSettings() {
        // Given
        val coauthor = userRepository.saveTestUser()
        val publishedPostId = savePost(PostStatusEnum.PUBLISHED)
        val privatePostId = savePost(PostStatusEnum.PRIVATE)
        val legacyDraftId = savePost(PostStatusEnum.DRAFT)
        val draftWithSettingsId = createDraft(mapOf("newSeriesTitle" to "인덱스 깊이 읽기"))
        val draftIds = listOf(legacyDraftId, draftWithSettingsId)
        draftIds.forEach { draftId -> postCoauthorRepository.saveCoauthors(draftId, listOf(coauthor.id!!)) }
        assertThat(dsl.fetchValues(POST_DRAFT_SETTINGS.POST_ID)).containsExactly(draftWithSettingsId)

        // When
        val responses =
            listOf(
                request(Method.GET, "/open-api/posts/$publishedPostId", null),
                request(Method.GET, "/open-api/posts/$privatePostId", null),
            ) + draftIds.map { draftId -> request(Method.GET, "$DRAFTS_PATH/$draftId", null, requester = coauthor) }

        // Then
        assertThat(responses).allSatisfy { response ->
            assertThat(response.statusCode).isEqualTo(200)
            assertThat(response.path<Map<String, Any?>>("data")).containsEntry("draftSettings", null)
        }
    }

    @Test
    @DisplayName("에이전트 운영자는 에이전트의 임시 저장 글을 읽고 고칠 수 있지만 발행 설정은 볼 수 없다")
    fun getDraftDetail_agentOperator_canEditWithoutDraftSettings() {
        // Given
        val agent = userRepository.saveTestAgent(jdbcTemplate, author)
        val draft = SavePostDraftRequest(title = "초안", content = "본문", newSeriesTitle = "새 시리즈")
        val postId = postDraftWriteService.createDraft(agent.id!!, draft).id
        val paths = listOf("$DRAFTS_PATH/$postId", "/api/users/me/posts/$postId", "/open-api/posts/$postId")

        // When
        val responses = paths.map { request(Method.GET, it, null) }
        val edit = request(Method.PATCH, "/api/posts/$postId", mapOf("title" to "고친 제목"))

        // Then
        assertThat(edit.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValue(POSTS.TITLE, POSTS.ID.eq(postId))).isEqualTo("고친 제목")
        assertThat(responses).allSatisfy { response ->
            assertThat(response.statusCode).isEqualTo(200)
            assertThat(response.path<Map<String, Any?>>("data")).containsEntry("canEdit", true).containsEntry("draftSettings", null)
        }
    }

    private fun createDraft(body: Map<String, Any?>): UUID = createdIdOf(request(Method.POST, DRAFTS_PATH, body))

    private fun createdIdOf(response: Response): UUID {
        assertThat(response.statusCode).isEqualTo(201)
        return UUID.fromString(response.path("data.id"))
    }

    private fun replaceDraft(
        postId: UUID,
        body: Map<String, Any?>,
    ): Response = request(Method.PUT, "$DRAFTS_PATH/$postId", body)

    private fun publishWithStatusOnly(
        postId: UUID,
        status: PostStatusEnum,
    ): Response = request(Method.PATCH, "/api/posts/$postId", mapOf("status" to status))

    // 본문 이미지 2장과 썸네일로 저장한 글에서 본문 이미지 한 장을 뺀다.
    private fun saveDraftWithRemovedImage(
        attachmentStatus: AttachmentStatus,
        saveDraft: (Map<String, Any?>) -> UUID,
    ): DraftWithRemovedImage {
        val (keptImageId, removedImageId, thumbnailId) = List(3) { saveTmpAttachment() }
        val imageIds = listOf(keptImageId, removedImageId)
        val body = mapOf("title" to "제목", "thumbnailAttachmentId" to thumbnailId)
        val postId = saveDraft(body + mapOf("content" to "$imageIds", "attachmentIds" to imageIds))
        val response = replaceDraft(postId, body + mapOf("content" to "$keptImageId", "attachmentIds" to listOf(keptImageId)))

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(statusesOfAttachmentsOwnedBy(postId)).isEqualTo((imageIds + thumbnailId).associateWith { attachmentStatus })
        assertThat(deletedObjectKeys).isEmpty()
        val removedObjectKey = attachmentRepository.findAllById(listOf(removedImageId)).single().objectKey
        return DraftWithRemovedImage(postId, keptImageId, thumbnailId, removedImageId, removedObjectKey)
    }

    private fun assertOnlyRemovedImageDeleted(draft: DraftWithRemovedImage) {
        val remainingIds = listOf(draft.keptImageId, draft.thumbnailId)
        assertThat(statusesOfAttachmentsOwnedBy(draft.postId)).isEqualTo(remainingIds.associateWith { AttachmentStatus.CONFIRMED })
        assertThat(attachmentRepository.existsById(draft.removedImageId)).isFalse()
        assertThat(deletedObjectKeys).containsExactly(draft.removedObjectKey)

        val detail = request(Method.GET, "/api/users/me/posts/${draft.postId}", null).jsonPath()
        assertThat(detail.getString("data.thumbnailAttachmentId")).isEqualTo(draft.thumbnailId.toString())
        assertThat(detail.getList<String>("data.attachmentPresignedUrls.attachmentId"))
            .containsExactlyInAnyOrderElementsOf(remainingIds.map { it.toString() })
    }

    // 본문과 이미지 목록의 첫 쌍으로 임시 저장한 뒤 나머지 쌍으로 차례로 바꾼다.
    private fun saveDraftInOrder(
        vararg contentsWithImageIds: Pair<String, List<UUID>>,
        thumbnailId: UUID? = null,
    ): UUID {
        val bodies =
            contentsWithImageIds.map { (content, imageIds) ->
                mapOf("title" to "제목", "content" to content, "attachmentIds" to imageIds, "thumbnailAttachmentId" to thumbnailId)
            }
        val postId = createDraft(bodies.first())
        bodies.drop(1).forEach { body -> assertThat(replaceDraft(postId, body).statusCode).isEqualTo(200) }
        return postId
    }

    private fun assertImagesOf(
        postId: UUID,
        statuses: Map<UUID, AttachmentStatus>,
    ) {
        assertThat(statusesOfAttachmentsOwnedBy(postId)).isEqualTo(statuses)
        assertThat(deletedObjectKeys).isEmpty()
        val detail = request(Method.GET, "/api/users/me/posts/$postId", null).jsonPath()
        val confirmedIds = statuses.filterValues { it == AttachmentStatus.CONFIRMED }.keys.map { it.toString() }
        assertThat(detail.getList<String>("data.attachmentPresignedUrls.attachmentId")).containsExactlyInAnyOrderElementsOf(confirmedIds)
    }

    private fun statusesOfAttachmentsOwnedBy(postId: UUID): Map<UUID, AttachmentStatus> =
        attachmentRepository.findAllByReferenceIdAndReferenceType(postId, AttachmentReferenceType.POST).associate { it.id!! to it.status }

    private fun getDraftSettings(postId: UUID): Map<String, Any?>? {
        val response = request(Method.GET, "$DRAFTS_PATH/$postId", null)
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.path<Map<String, Any?>>("data")).containsKey("draftSettings")
        return response.path("data.draftSettings")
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

    private fun savePost(
        status: PostStatusEnum,
        writer: User = author,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = writer, status = status)).id!!

    private fun saveSeries(
        creator: User,
        organizationId: UUID? = null,
    ): UUID =
        seriesRepository.save(
            Series(creator = creator, organizationId = organizationId, title = "인덱스 깊이 읽기", description = null),
        ).id!!

    private fun saveJoinedOrganization(): UUID {
        val organization = organizationRepository.saveTestOrganization()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        return organization.id!!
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
                uploaderId = author.id,
            ),
        ).id!!

    private data class DraftWithRemovedImage(
        val postId: UUID,
        val keptImageId: UUID,
        val thumbnailId: UUID,
        val removedImageId: UUID,
        val removedObjectKey: String,
    )

    companion object {
        private const val DRAFTS_PATH = "/api/posts/drafts"
    }
}
