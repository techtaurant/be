package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import com.techtaurant.mainserver.jooq.tables.NotificationRecipients.Companion.NOTIFICATION_RECIPIENTS
import com.techtaurant.mainserver.jooq.tables.PostCoauthors.Companion.POST_COAUTHORS
import com.techtaurant.mainserver.jooq.tables.PostDraftSettings.Companion.POST_DRAFT_SETTINGS
import com.techtaurant.mainserver.jooq.tables.PostTags.Companion.POST_TAGS
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.RoomMembers.Companion.ROOM_MEMBERS
import com.techtaurant.mainserver.jooq.tables.SeriesPosts.Companion.SERIES_POSTS
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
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
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

@DisplayName("임시 저장 글을 발행할 때의 규칙 통합 테스트")
class PostDraftPublishIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var userFollowRepository: UserFollowRepository

    @Autowired private lateinit var organizationRepository: OrganizationRepository

    @Autowired private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired private lateinit var postRepository: PostRepository

    @Autowired private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired private lateinit var categoryRepository: CategoryRepository

    @Autowired private lateinit var seriesRepository: SeriesRepository

    @Autowired private lateinit var seriesPostRepository: SeriesPostRepository

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var dsl: DSLContext

    private lateinit var author: User

    @BeforeEach
    fun saveAuthor() {
        author = userRepository.saveTestUser()
    }

    @Test
    @DisplayName("3일 전에 저장한 임시 저장 글을 발행하면 작성 시각이 지금이 되고 최신순 목록의 첫 글이 된다")
    fun updatePost_publishOldDraft_becomesLatestPost() {
        // Given
        val draftId = createOldDraft()
        val yesterdayPostId = savePost(PostStatusEnum.PUBLISHED, createdAt = daysAgo(1))
        val publishStartedAt = Instant.now().truncatedTo(ChronoUnit.MICROS)

        // When
        val response = updatePost(draftId, PUBLISH_BODY)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(createdAtOf(draftId)).isAfterOrEqualTo(publishStartedAt)
        val latestPostIds = request(Method.GET, "/open-api/posts?sort=LATEST").path<List<String>>("data.content.id")
        assertThat(latestPostIds).containsExactly(draftId.toString(), yesterdayPostId.toString())
    }

    @Test
    @DisplayName("임시 저장 글을 발행하고 다시 고쳐도 팔로워는 알림을 하나만 받는다")
    fun updatePost_publishDraftAndEdit_notifiesFollowerOnce() {
        // Given
        val follower = saveFollower()
        val draftId = createDraft()

        // When
        val publishResponse = updatePost(draftId, PUBLISH_BODY)
        val editResponse = updatePost(draftId, PUBLISH_BODY + ("title" to "고친 제목"))

        // Then
        assertThat(listOf(publishResponse, editResponse).map { it.statusCode }).containsOnly(200)
        assertThat(countNotificationsOf(follower)).isOne()
    }

    @Test
    @DisplayName("임시 저장 글을 비공개로 발행하면 작성 시각은 지금이 되고 팔로워에게 알리지 않는다")
    fun updatePost_publishOldDraftAsPrivate_updatesCreatedAtWithoutNotification() {
        // Given
        val follower = saveFollower()
        val draftId = createOldDraft()
        val publishStartedAt = Instant.now().truncatedTo(ChronoUnit.MICROS)

        // When
        val response = updatePost(draftId, PUBLISH_BODY + ("status" to PostStatusEnum.PRIVATE))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(createdAtOf(draftId)).isAfterOrEqualTo(publishStartedAt)
        assertThat(countNotificationsOf(follower)).isZero()
    }

    @Test
    @DisplayName("비공개 글을 공개로 바꿔도 작성 시각은 그대로이고 팔로워에게 알리지 않는다")
    fun updatePost_privateToPublished_keepsCreatedAtWithoutNotification() {
        // Given
        val follower = saveFollower()
        val postId = savePost(PostStatusEnum.PRIVATE, createdAt = daysAgo(3))
        val createdAtBefore = createdAtOf(postId)

        // When
        val response = updatePost(postId, mapOf("status" to PostStatusEnum.PUBLISHED))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValue(POSTS.STATUS, POSTS.ID.eq(postId))).isEqualTo(PostStatusEnum.PUBLISHED)
        assertThat(createdAtOf(postId)).isEqualTo(createdAtBefore)
        assertThat(countNotificationsOf(follower)).isZero()
    }

    @Test
    @DisplayName("조직과 새 카테고리를 골라 임시 저장 글을 발행하면 조직의 글 목록에 보이고 카테고리도 조직의 것이 된다")
    fun updatePost_publishDraftToOrganization_becomesOrganizationPost() {
        // Given
        val organization = saveOrganizationOf(author)
        val settings = mapOf("organizationId" to organization.id, "categoryPath" to "PostgreSQL")
        val draftId = createDraft(settings)

        // When
        val response = updatePost(draftId, PUBLISH_BODY + settings)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        val organizationPosts = request(Method.GET, "/open-api/organizations/${organization.id}/posts")
        assertThat(organizationPosts.path<List<String>>("data.content.id")).containsExactly(draftId.toString())
        val category = dsl.selectFrom(CATEGORIES).fetchSingle()
        assertThat(category.organizationId).isEqualTo(organization.id)
        assertThat(category.userId).isNull()
        assertThat(dsl.fetchValues(POSTS.CATEGORY_ID)).containsExactly(category.id)
        assertThat(dsl.fetchCount(POST_DRAFT_SETTINGS)).isZero()
    }

    @Test
    @DisplayName("설정을 바꿔 저장한 임시 저장 글을 발행하면 그 글의 발행 설정만 지워진다")
    fun updatePost_publishReplacedDraft_deletesOnlyItsSettings() {
        // Given
        val draftId = createDraft()
        val otherDraftId = createDraft()
        val replaceResponse = request(Method.PUT, "$DRAFTS_PATH/$draftId", mapOf("title" to "바꾼 제목", "tags" to listOf("PostgreSQL")))
        assertThat(replaceResponse.statusCode).isEqualTo(200)

        // When
        val response = updatePost(draftId, PUBLISH_BODY)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValues(POST_DRAFT_SETTINGS.POST_ID)).containsExactly(otherDraftId)
    }

    @ParameterizedTest
    @EnumSource(PostStatusEnum::class, names = ["PUBLISHED", "PRIVATE"])
    @DisplayName("나간 조직으로 임시 저장 글을 발행하면 403을 받고 글과 설정이 그대로 남아 다시 발행할 수 있다")
    fun updatePost_publishDraftToLeftOrganization_keepsDraftPublishable(status: PostStatusEnum) {
        // Given
        val organization = saveOrganizationOf(author)
        val draftId = createDraft(mapOf("organizationId" to organization.id))
        organizationMemberRepository.deleteByOrganizationIdAndUserId(organization.id!!, author.id!!)
        val rowsBefore = postAndSettingsRows()
        val body = PUBLISH_BODY + ("status" to status)

        // When
        val rejectedResponse = updatePost(draftId, body + ("organizationId" to organization.id))
        val rowsAfterRejection = postAndSettingsRows()
        val retriedResponse = updatePost(draftId, body)

        // Then
        assertThat(errorOf(rejectedResponse)).isEqualTo(403 to 9009)
        assertThat(rowsAfterRejection).isEqualTo(rowsBefore)
        assertThat(retriedResponse.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValues(POSTS.ORGANIZATION_ID)).containsOnlyNulls()
        assertThat(dsl.fetchValues(POSTS.STATUS)).containsExactly(status)
    }

    @Test
    @DisplayName("요청한 공동 저자와 작성자 중 한 명이라도 조직 멤버가 아니면 발행할 때 403을 받고, 둘 다 멤버가 되면 발행된다")
    fun updatePost_requesterOrAuthorNotMember_rejectsUntilBothAreMembers() {
        // Given
        val coauthor = userRepository.saveTestUser()
        val organizationOfAuthor = saveOrganizationOf(author)
        val organizationOfCoauthor = saveOrganizationOf(coauthor, "다른 식당")
        val draftId = savePost(PostStatusEnum.DRAFT)
        postCoauthorRepository.saveCoauthors(draftId, listOf(coauthor.id!!))
        val rowsBefore = postAndSettingsRows()

        // When
        val errors =
            listOf(organizationOfAuthor, organizationOfCoauthor)
                .map { organization -> errorOf(updatePost(draftId, PUBLISH_BODY + ("organizationId" to organization.id), coauthor)) }
        val rowsAfterRejections = postAndSettingsRows()
        organizationMemberRepository.saveTestMember(organizationOfAuthor, coauthor, OrganizationRole.MEMBER)
        val acceptedResponse = updatePost(draftId, PUBLISH_BODY + ("organizationId" to organizationOfAuthor.id), coauthor)

        // Then
        assertThat(errors).hasSize(2).containsOnly(403 to 9009)
        assertThat(rowsAfterRejections).isEqualTo(rowsBefore)
        assertThat(acceptedResponse.statusCode).isEqualTo(200)
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(draftId)).containsExactly(coauthor.id)
    }

    @Test
    @DisplayName("조직 멤버가 아닌 공동 저자가 남으면 조직으로 발행할 때 400을 받고, 그 공동 저자를 빼면 발행된다")
    fun updatePost_remainingCoauthorNotMember_rejectsUntilRemoved() {
        // Given
        val organization = saveOrganizationOf(author)
        val nonMember = userRepository.saveTestUser()
        val draftId = savePost(PostStatusEnum.DRAFT)
        postCoauthorRepository.saveCoauthors(draftId, listOf(nonMember.id!!))
        val rowsBefore = postAndSettingsRows()
        val publishBody = PUBLISH_BODY + ("organizationId" to organization.id)

        // When
        val omittedCoauthorsError = errorOf(updatePost(draftId, publishBody))
        val sameCoauthorsError = errorOf(updatePost(draftId, publishBody + ("coauthorIds" to listOf(nonMember.id))))
        val rowsAfterRejections = postAndSettingsRows()
        val removedCoauthorResponse = updatePost(draftId, publishBody + ("coauthorIds" to emptyList<UUID>()))

        // Then
        assertThat(listOf(omittedCoauthorsError, sameCoauthorsError)).containsOnly(400 to 2013)
        assertThat(rowsAfterRejections).isEqualTo(rowsBefore)
        assertThat(removedCoauthorResponse.statusCode).isEqualTo(200)
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(draftId)).isEmpty()
    }

    @Test
    @DisplayName("개인이나 다른 조직의 카테고리가 있는 임시 저장 글을 카테고리 없이 조직으로 발행하면 같은 경로의 그 조직 카테고리로 바뀐다")
    fun updatePost_categoryOfOtherOwnerOmitted_movesToSamePathOfOrganization() {
        // Given
        val organization = saveOrganizationOf(author)
        val previousOrganizationId = saveOrganizationOf(author, "다른 식당").id
        val draftIds =
            listOf(
                savePost(PostStatusEnum.DRAFT, category = saveNestedCategory(user = author)),
                savePost(
                    PostStatusEnum.DRAFT,
                    organizationId = previousOrganizationId,
                    category = saveNestedCategory(organizationId = previousOrganizationId),
                ),
            )

        // When
        val responses = draftIds.map { draftId -> updatePost(draftId, PUBLISH_BODY + ("organizationId" to organization.id)) }

        // Then
        assertThat(responses.map { it.statusCode }).hasSize(2).containsOnly(200)
        val categories = draftIds.map { draftId -> postRepository.findPostByIdWithAuthorForUpdate(draftId)!!.category!! }
        assertThat(categories.map { it.path to it.organizationId }).hasSize(2).containsOnly("backend/PostgreSQL" to organization.id)
    }

    @Test
    @DisplayName("개인 시리즈에 담긴 임시 저장 글을 조직으로 발행하면 그 시리즈에서 빠지고 요청에 담긴 조직 시리즈에만 담긴다")
    fun updatePost_draftInPersonalSeriesPublishedToOrganization_keepsOnlyRequestedSeries() {
        // Given
        val organization = saveOrganizationOf(author)
        val personalSeriesId = saveSeries(organizationId = null)
        val organizationSeriesId = saveSeries(organization.id)
        val draftIds = List(2) { savePost(PostStatusEnum.DRAFT).also { seriesPostRepository.appendPost(personalSeriesId, it) } }
        val publishBody = PUBLISH_BODY + ("organizationId" to organization.id)

        // When
        val omittedSeriesResponse = updatePost(draftIds[0], publishBody)
        val requestedSeriesResponse = updatePost(draftIds[1], publishBody + ("seriesIds" to listOf(organizationSeriesId)))

        // Then
        assertThat(draftIds.map(seriesPostRepository::findSeriesIdsByPostId)).containsExactly(emptyList(), listOf(organizationSeriesId))
        assertThat(listOf(omittedSeriesResponse, requestedSeriesResponse).map { it.statusCode }).containsOnly(200)
    }

    @Test
    @DisplayName("공동 저자가 둘 다 멤버인 조직으로 임시 저장 글을 발행하면 작성자의 개인 시리즈에서 글이 빠진다")
    fun updatePost_coauthorPublishesDraftToOrganization_removesFromAuthorPersonalSeries() {
        // Given
        val coauthor = userRepository.saveTestUser()
        val organization = saveOrganizationOf(author, coauthor = coauthor)
        val draftId = savePost(PostStatusEnum.DRAFT)
        postCoauthorRepository.saveCoauthors(draftId, listOf(coauthor.id!!))
        val personalSeriesId = saveSeries(organizationId = null)
        seriesPostRepository.appendPost(personalSeriesId, draftId)
        assertThat(seriesPostRepository.findSeriesIdsByPostId(draftId)).containsExactly(personalSeriesId)

        // When
        val response = updatePost(draftId, PUBLISH_BODY + ("organizationId" to organization.id), coauthor)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        val post = dsl.selectFrom(POSTS).where(POSTS.ID.eq(draftId)).fetchSingle()
        assertThat(post.status).isEqualTo(PostStatusEnum.PUBLISHED)
        assertThat(post.organizationId).isEqualTo(organization.id)
        assertThat(seriesPostRepository.findSeriesIdsByPostId(draftId)).isEmpty()
    }

    @ParameterizedTest
    @CsvSource("PUBLISHED, false", "PRIVATE, false", "PUBLISHED, true", "PRIVATE, true")
    @DisplayName("임시 저장 설정에 조직이 있어도 발행할 때 보낸 조직을 따르고 생략하면 개인 글이 된다")
    fun updatePost_draftWithOrganizationSetting_usesOnlyRequestedOrganization(
        status: PostStatusEnum,
        sendsOrganization: Boolean,
    ) {
        // Given
        val draftId = createDraft(mapOf("organizationId" to saveOrganizationOf(author).id))
        val requestedId = if (sendsOrganization) saveOrganizationOf(author, "다른 식당").id else null
        val organizationBody = requestedId?.let { mapOf("organizationId" to it) }.orEmpty()

        // When
        val response = updatePost(draftId, PUBLISH_BODY + ("status" to status) + organizationBody)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        val post = dsl.selectFrom(POSTS).where(POSTS.ID.eq(draftId)).fetchSingle()
        assertThat(post.status).isEqualTo(status)
        assertThat(post.organizationId).isEqualTo(requestedId)
        assertThat(dsl.fetchCount(POST_DRAFT_SETTINGS)).isZero()
    }

    @ParameterizedTest
    @EnumSource(PostStatusEnum::class, names = ["PUBLISHED", "PRIVATE"])
    @DisplayName("글에 조직이 정해진 임시 저장 글을 조직 없이 발행하면 그 조직의 글로 남는다")
    fun updatePost_draftWithOwnOrganizationPublishedWithoutOrganization_keepsOrganization(status: PostStatusEnum) {
        // Given
        val organization = saveOrganizationOf(author)
        val draftId = savePost(PostStatusEnum.DRAFT, organizationId = organization.id)

        // When
        val response = updatePost(draftId, PUBLISH_BODY + ("status" to status))

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValues(POSTS.STATUS)).containsExactly(status)
        assertThat(dsl.fetchValues(POSTS.ORGANIZATION_ID)).containsExactly(organization.id)
    }

    @ParameterizedTest
    @CsvSource("PUBLISHED, same", "PUBLISHED, omitted", "PUBLISHED, other", "PRIVATE, same", "PRIVATE, omitted", "PRIVATE, other")
    @DisplayName("작성자가 떠난 조직의 임시 저장 글을 공동 저자가 발행하면 403을 받고 아무것도 바뀌지 않으며, 작성자가 돌아오면 발행된다")
    fun updatePost_coauthorPublishesDraftOfLeftAuthor_rejectsUntilAuthorReturns(
        status: PostStatusEnum,
        requestedOrganization: String,
    ) {
        // Given
        val follower = saveFollower()
        val coauthor = userRepository.saveTestUser()
        val organization = saveOrganizationOf(author, coauthor = coauthor)
        val otherOrganization = saveOrganizationOf(author, "다른 식당", coauthor)
        val draftId = createOrganizationDraft(organization.id!!, coauthor)
        organizationMemberRepository.deleteByOrganizationIdAndUserId(organization.id!!, author.id!!)
        val rowsBefore = publicationRows()
        val requestedOrganizationId = mapOf("same" to organization.id, "other" to otherOrganization.id)[requestedOrganization]
        val organizationBody = requestedOrganizationId?.let { mapOf("organizationId" to it) }.orEmpty()
        val publishBody = PUBLISH_BODY + ("status" to status) + organizationBody

        // When
        val rejectedResponse = updatePost(draftId, publishBody, coauthor)
        val rowsAfterRejection = publicationRows()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val acceptedResponse = updatePost(draftId, publishBody, coauthor)

        // Then
        assertThat(errorOf(rejectedResponse)).isEqualTo(403 to 9009)
        assertThat(rowsAfterRejection).isEqualTo(rowsBefore)
        assertThat(acceptedResponse.statusCode).isEqualTo(200)
        val expectedCount = if (status == PostStatusEnum.PUBLISHED) 1 else 0
        assertThat(listOf(countNotificationsOf(follower), dsl.fetchCount(ROOM_MEMBERS))).containsOnly(expectedCount)
    }

    @ParameterizedTest
    @EnumSource(PostStatusEnum::class)
    @DisplayName("작성자가 떠난 조직의 글을 공동 저자가 상태를 바꾸지 않고 고치면, 같은 조직을 보내든 생략하든 고쳐진다")
    fun updatePost_coauthorEditsPostOfLeftAuthor_keepsStatus(status: PostStatusEnum) {
        // Given
        val coauthor = userRepository.saveTestUser()
        val organization = saveOrganizationOf(author, coauthor = coauthor)
        val postId = savePost(status, organizationId = organization.id)
        postCoauthorRepository.saveCoauthors(postId, listOf(coauthor.id!!))
        organizationMemberRepository.deleteByOrganizationIdAndUserId(organization.id!!, author.id!!)

        // When
        val responses =
            listOf(emptyMap(), mapOf("status" to status), mapOf("organizationId" to organization.id))
                .map { body -> updatePost(postId, body + ("title" to "고친 제목"), coauthor) }

        // Then
        assertThat(responses.map { it.statusCode }).hasSize(3).containsOnly(200)
        assertThat(responses.map { it.path<String>("data.title") }).containsOnly("고친 제목")
        assertThat(dsl.fetchValues(POSTS.STATUS)).containsExactly(status)
        assertThat(dsl.fetchValues(POSTS.ORGANIZATION_ID)).containsExactly(organization.id)
    }

    @Test
    @DisplayName("작성자가 남아 있는 조직의 임시 저장 글은 공동 저자가 둘 다 멤버인 다른 조직으로 발행할 수 있다")
    fun updatePost_coauthorPublishesOrganizationDraftToOtherOrganization_movesPost() {
        // Given
        val coauthor = userRepository.saveTestUser()
        val organization = saveOrganizationOf(author, coauthor = coauthor)
        val otherOrganization = saveOrganizationOf(author, "다른 식당", coauthor)
        val draftId = createOrganizationDraft(organization.id!!, coauthor)

        // When
        val response = updatePost(draftId, PUBLISH_BODY + ("organizationId" to otherOrganization.id), coauthor)

        // Then
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(dsl.fetchValues(POSTS.ORGANIZATION_ID)).containsExactly(otherOrganization.id)
    }

    @ParameterizedTest
    @EnumSource(PostStatusEnum::class, names = ["PUBLISHED", "PRIVATE"])
    @DisplayName("발행한 글에 다른 조직을 보내면 400을 받고, 지금과 같은 조직을 보내면 고쳐진다")
    fun updatePost_organizationOfPublishedPost_rejectsOnlyDifferentOrganization(status: PostStatusEnum) {
        // Given
        val organization = saveOrganizationOf(author)
        val otherOrganization = saveOrganizationOf(author, "다른 식당")
        val personalPostId = savePost(PostStatusEnum.PUBLISHED)
        val privatePostId = savePost(PostStatusEnum.PRIVATE)
        val organizationPostId = savePost(status, organizationId = organization.id)
        val rowsBefore = postAndSettingsRows()

        // When
        val errors =
            listOf(personalPostId, privatePostId, organizationPostId)
                .map { postId -> errorOf(updatePost(postId, mapOf("organizationId" to otherOrganization.id, "title" to "거절될 제목"))) }
        val rowsAfterRejections = postAndSettingsRows()
        val sameOrganizationResponse = updatePost(organizationPostId, mapOf("organizationId" to organization.id, "title" to "고친 제목"))

        // Then
        assertThat(errors).hasSize(3).containsOnly(400 to 2017)
        assertThat(rowsAfterRejections).isEqualTo(rowsBefore)
        assertThat(sameOrganizationResponse.statusCode).isEqualTo(200)
        assertThat(sameOrganizationResponse.path<String>("data.title")).isEqualTo("고친 제목")
        assertThat(dsl.fetchValue(POSTS.ORGANIZATION_ID, POSTS.ID.eq(organizationPostId))).isEqualTo(organization.id)
    }

    @Test
    @DisplayName("공개 글과 비공개 글을 임시 저장으로 되돌리면 409를 받고, 이어서 임시 저장 글로 바꿔 저장해도 404를 받아 글이 그대로다")
    fun updatePost_publishedPostToDraft_returnsConflictWithoutChange() {
        // Given
        val postIds = listOf(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE).map { status -> savePost(status) }
        val rowsBefore = postAndSettingsRows()

        // When
        val revertErrors =
            postIds.map { postId -> errorOf(updatePost(postId, mapOf("title" to "옛 탭의 제목", "status" to PostStatusEnum.DRAFT))) }
        val replaceErrors = postIds.map { postId -> errorOf(request(Method.PUT, "$DRAFTS_PATH/$postId", mapOf("title" to "옛 탭의 제목"))) }

        // Then
        assertThat(revertErrors).hasSize(2).containsOnly(409 to 2016)
        assertThat(replaceErrors).hasSize(2).containsOnly(404 to 2001)
        assertThat(postAndSettingsRows()).isEqualTo(rowsBefore)
    }

    @Test
    @DisplayName("공개 글과 비공개 글에 상태 없이 빈 제목이나 빈 본문만 보내면 400을 받고 글이 그대로다")
    fun updatePost_blankTitleOrContentOfPublishedPost_returnsBadRequestWithoutChange() {
        // Given
        val postIds = listOf(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE).map { status -> savePost(status) }
        val rowsBefore = postAndSettingsRows()

        // When
        val titleErrors = postIds.map { postId -> errorOf(updatePost(postId, mapOf("title" to ""))) }
        val contentErrors = postIds.map { postId -> errorOf(updatePost(postId, mapOf("content" to ""))) }

        // Then
        assertThat(titleErrors).hasSize(2).containsOnly(400 to 2008)
        assertThat(contentErrors).hasSize(2).containsOnly(400 to 2009)
        assertThat(postAndSettingsRows()).isEqualTo(rowsBefore)
    }

    private fun createDraft(settings: Map<String, Any?> = emptyMap()): UUID {
        val response = request(Method.POST, DRAFTS_PATH, mapOf("title" to "초안", "content" to "본문") + settings)
        assertThat(response.statusCode).isEqualTo(201)
        return UUID.fromString(response.path("data.id"))
    }

    private fun createOrganizationDraft(
        organizationId: UUID,
        coauthor: User,
    ): UUID {
        val settings = mapOf("organizationId" to organizationId, "categoryPath" to "backend", "tags" to listOf("PostgreSQL"))
        val response =
            request(Method.POST, "/api/posts", mapOf("title" to "초안", "content" to "본문", "status" to PostStatusEnum.DRAFT) + settings)
        assertThat(response.statusCode).isEqualTo(201)
        val draftId = UUID.fromString(response.path("data.id"))
        postCoauthorRepository.saveCoauthors(draftId, listOf(coauthor.id!!))
        seriesPostRepository.appendPost(saveSeries(organizationId), draftId)
        dsl.insertInto(POST_DRAFT_SETTINGS).set(POST_DRAFT_SETTINGS.POST_ID, draftId).execute()
        return draftId
    }

    private fun createOldDraft(): UUID {
        val draftId = createDraft()
        dsl.update(POSTS).set(POSTS.CREATED_AT_UTC, daysAgo(3).atOffset(ZoneOffset.UTC)).where(POSTS.ID.eq(draftId)).execute()
        return draftId
    }

    private fun savePost(
        status: PostStatusEnum,
        createdAt: Instant = Instant.now(),
        organizationId: UUID? = null,
        category: Category? = null,
    ): UUID {
        val post =
            Post(
                title = "글",
                content = "본문",
                author = author,
                category = category,
                status = status,
                organizationId = organizationId,
            )
        return postRepository.save(post.apply { this.createdAt = createdAt }).id!!
    }

    private fun saveNestedCategory(
        user: User? = null,
        organizationId: UUID? = null,
    ): Category {
        val parent = categoryRepository.save(Category(user, "backend", "backend", depth = 1, organizationId = organizationId))
        return categoryRepository.save(
            Category(user, "PostgreSQL", "backend/PostgreSQL", depth = 2, parent, organizationId = organizationId),
        )
    }

    private fun saveSeries(organizationId: UUID?): UUID =
        seriesRepository.save(Series(creator = author, organizationId = organizationId, title = "시리즈", description = null)).id!!

    private fun saveOrganizationOf(
        member: User,
        name: String = "테크식당",
        coauthor: User? = null,
    ): Organization {
        val organization = organizationRepository.saveTestOrganization(name)
        listOfNotNull(member, coauthor).forEach { organizationMemberRepository.saveTestMember(organization, it, OrganizationRole.MEMBER) }
        return organization
    }

    private fun saveFollower(): User {
        val follower = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(follower, author))
        return follower
    }

    private fun updatePost(
        postId: UUID,
        body: Map<String, Any?>,
        requester: User = author,
    ): Response = request(Method.PATCH, "/api/posts/$postId", body, requester)

    private fun request(
        method: Method,
        path: String,
        body: Map<String, Any?>? = null,
        requester: User = author,
    ): Response =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .apply { body?.let(::body) }
            .request(method, path)

    private fun errorOf(response: Response): Pair<Int, Int> = response.statusCode to response.path("status")

    private fun createdAtOf(postId: UUID): Instant =
        dsl.select(POSTS.CREATED_AT_UTC).from(POSTS).where(POSTS.ID.eq(postId)).fetchSingle().value1()!!.toInstant()

    private fun countNotificationsOf(user: User): Int = dsl.fetchCount(NOTIFICATION_RECIPIENTS, NOTIFICATION_RECIPIENTS.USER_ID.eq(user.id))

    private fun postAndSettingsRows(): List<String> =
        listOf(
            dsl.selectFrom(POSTS).orderBy(POSTS.ID).fetch().formatJSON(),
            dsl.selectFrom(POST_DRAFT_SETTINGS).orderBy(POST_DRAFT_SETTINGS.POST_ID).fetch().formatJSON(),
        )

    private fun publicationRows(): List<String> =
        postAndSettingsRows() +
            listOf(POST_TAGS, POST_COAUTHORS, SERIES_POSTS, CATEGORIES, ROOM_MEMBERS, NOTIFICATION_RECIPIENTS)
                .map { table -> dsl.select().from(table).fetch().formatJSON() }

    private fun daysAgo(days: Long): Instant = Instant.now().minus(days, ChronoUnit.DAYS)

    companion object {
        private const val DRAFTS_PATH = "/api/posts/drafts"
        private val PUBLISH_BODY = mapOf("title" to "발행한 제목", "content" to "발행한 본문", "status" to PostStatusEnum.PUBLISHED)
    }
}
