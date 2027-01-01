package com.techtaurant.mainserver.post.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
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
import com.techtaurant.mainserver.post.application.ExpiredDraftCleanupService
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
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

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

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var dsl: DSLContext

    private lateinit var author: User

    @BeforeEach
    fun saveAuthor() {
        author = userRepository.saveTestUser()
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

    private fun createDraft(body: Map<String, Any?>): UUID = createdIdOf(request(Method.POST, DRAFTS_PATH, body))

    private fun createdIdOf(response: Response): UUID {
        assertThat(response.statusCode).isEqualTo(201)
        return UUID.fromString(response.path("data.id"))
    }

    private fun replaceDraft(
        postId: UUID,
        body: Map<String, Any?>,
    ): Response = request(Method.PUT, "$DRAFTS_PATH/$postId", body)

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
            ),
        ).id!!

    companion object {
        private const val DRAFTS_PATH = "/api/posts/drafts"
    }
}
