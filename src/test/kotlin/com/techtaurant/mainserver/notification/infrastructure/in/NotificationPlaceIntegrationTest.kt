package com.techtaurant.mainserver.notification.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.comment.entity.Comment
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("알림이 일어난 곳 통합 테스트")
class NotificationPlaceIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var commentRepository: CommentRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var notificationWriteService: NotificationWriteService

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: User
    private lateinit var actor: User
    private lateinit var recipient: User
    private lateinit var organization: Organization

    @BeforeEach
    fun saveUsersAndOrganization() {
        author = userRepository.saveTestUser(name = "하나")
        actor = userRepository.saveTestUser(name = "코틀린김")
        recipient = userRepository.saveTestUser(name = "받는 사람")
        organization = organizationRepository.saveTestOrganization("코틀린 서울")
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(PostStatusEnum::class, names = ["PUBLISHED", "PRIVATE"])
    @DisplayName("개인 글의 댓글·답글·추천·새 글 알림은 글이 비공개로 바뀌어도 모두 글쓴이의 블로그에서 일어난 일로 보인다")
    fun getMyNotifications_personalPost_returnsAuthorBlog(postStatus: PostStatusEnum) {
        // Given
        notifyEveryPostActivity(savePost(status = postStatus))

        // When
        val notifications = getNotifications()

        // Then
        assertThat(placeTextsOf(notifications)).isEqualTo(POST_ACTIVITY_TYPES.associateWith { "하나 블로그" })
    }

    @Test
    @DisplayName("조직 글의 댓글·답글·추천·새 글 알림은 모두 그 조직에서 일어난 일로 보인다")
    fun getMyNotifications_organizationPost_returnsOrganizationName() {
        // Given
        notifyEveryPostActivity(savePost(organizationId = organization.id))

        // When
        val notifications = getNotifications()

        // Then
        assertThat(placeTextsOf(notifications)).isEqualTo(POST_ACTIVITY_TYPES.associateWith { "코틀린 서울" })
    }

    @Test
    @DisplayName("조직 초대, 가입 요청, 가입 승인, 관리자의 글·시리즈 삭제 알림은 모두 그 조직에서 일어난 일로 보인다")
    fun getMyNotifications_organizationActivity_returnsOrganizationName() {
        // Given
        notifyEveryOrganizationActivity()

        // When
        val notifications = getNotifications()

        // Then
        assertThat(notifications.map { it["type"] to it["placeText"] }).containsExactlyInAnyOrder(
            "ORGANIZATION_INVITE" to "코틀린 서울",
            "ORGANIZATION_JOIN_REQUESTED" to "코틀린 서울",
            "ORGANIZATION_JOIN_APPROVED" to "코틀린 서울",
            "CONTENT_DELETED_BY_ADMIN" to "코틀린 서울",
            "CONTENT_DELETED_BY_ADMIN" to "코틀린 서울",
        )
    }

    @Test
    @DisplayName("팔로우 알림의 placeText와 모든 종류의 알림의 roomId, lineId는 키가 있고 값이 null이다")
    fun getMyNotifications_everyType_returnsNullForAbsentPlaceAndDestination() {
        // Given
        notifyEveryPostActivity(savePost())
        notifyEveryOrganizationActivity()
        notificationWriteService.createFollowNotification(actor.id!!, recipient.id!!)

        // When
        val notifications = getNotifications()

        // Then
        assertThat(notifications.single { it["type"] == "FOLLOW" }).containsEntry("placeText", null)
        assertThat(notifications).hasSize(11).allSatisfy { notification ->
            assertThat(notification).containsEntry("roomId", null).containsEntry("lineId", null)
        }
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = ["ko|하나 블로그", "en|하나's blog", "ja|하나のブログ", "zh|하나的博客"])
    @DisplayName("개인 글의 알림이 일어난 곳은 요청한 언어로 보이고, 조직 이름은 언어가 달라도 그대로다")
    fun getMyNotifications_withLanguage_returnsLocalizedAuthorBlog(
        language: String,
        expectedAuthorBlog: String,
    ) {
        // Given
        notifyReply(savePost())
        notificationWriteService.createPostLikeNotification(actor.id!!, recipient.id!!, savePost(organizationId = organization.id).id!!)

        // When
        val notifications = getNotifications(language)

        // Then
        assertThat(placeTextsOf(notifications)).isEqualTo(mapOf("COMMENT_REPLY" to expectedAuthorBlog, "POST_LIKE" to "코틀린 서울"))
    }

    @Test
    @DisplayName("글이나 조직이 삭제된 알림은 장소만 null이 되고, 남아 있는 글의 알림과 함께 목록이 그대로 열린다")
    fun getMyNotifications_deletedPostAndOrganization_returnsNullPlaceTextWithRemainingNotifications() {
        // Given
        val deletedPost = savePost()
        notifyReply(deletedPost)
        notificationWriteService.createOrganizationInviteNotification(actor.id!!, listOf(recipient.id!!), organization.id!!)
        notificationWriteService.createPostLikeNotification(actor.id!!, recipient.id!!, savePost().id!!)
        postRepository.delete(deletedPost)
        jdbcTemplate.update("DELETE FROM organizations WHERE id = ?", organization.id)

        // When
        val notifications = getNotifications()

        // Then
        assertThat(placeTextsOf(notifications))
            .isEqualTo(mapOf("COMMENT_REPLY" to null, "ORGANIZATION_INVITE" to null, "POST_LIKE" to "하나 블로그"))
        assertThat(notifications).allSatisfy { assertThat(it).containsKey("placeText") }
    }

    @Test
    @DisplayName("글쓴이와 조직이 서로 다른 알림이 늘어도 알림이 1개일 때와 같은 횟수로 조회한다")
    fun getMyNotifications_moreAuthorsAndOrganizations_executesSameNumberOfStatements() {
        // Given
        notifyReply(savePost(organizationId = organization.id))
        val statementCountOfOneNotification = sqlStatementCounter.countStatements { getNotifications() }
        repeat(5) { index ->
            notifyReply(savePost(organizationId = organizationRepository.saveTestOrganization("조직 $index").id))
            notifyReply(savePost(author = userRepository.saveTestUser(name = "글쓴이 $index")))
        }

        // When
        var notifications = emptyList<Map<String, Any?>>()
        val statementCountOfElevenNotifications = sqlStatementCounter.countStatements { notifications = getNotifications() }

        // Then
        assertThat(notifications.map { it["placeText"] })
            .containsExactlyInAnyOrderElementsOf(listOf("코틀린 서울") + (0..4).flatMap { listOf("조직 $it", "글쓴이 $it 블로그") })
        assertThat(statementCountOfElevenNotifications).isEqualTo(statementCountOfOneNotification)
    }

    @Test
    @DisplayName("API 문서의 알림 항목은 placeText, roomId, lineId를 필수가 아닌 문자열로 싣고, lineId는 UUID로 적지 않는다")
    fun getOpenApiDocs_exposesPlaceAndDestinationFields() {
        // When
        val apiDocs = RestAssured.given().get("/v3/api-docs").jsonPath()

        // Then
        val schemaPath = "components.schemas.NotificationListItemResponse"
        val fields = apiDocs.getMap<String, Map<String, Any?>>("$schemaPath.properties")
        assertThat(listOf("placeText", "roomId", "lineId").map { fields[it]?.get("type") to fields[it]?.get("format") })
            .containsExactly("string" to null, "string" to "uuid", "string" to null)
        assertThat(apiDocs.getList<String>("$schemaPath.required")).doesNotContain("placeText", "roomId", "lineId")
    }

    private fun getNotifications(language: String = "ko"): List<Map<String, Any?>> {
        val response = jwtTokenProvider.requestAs(recipient).header("Accept-Language", language).get("/api/notifications")
        assertThat(response.statusCode).isEqualTo(200)
        return response.jsonPath().getList("data.content")
    }

    private fun placeTextsOf(notifications: List<Map<String, Any?>>): Map<Any?, Any?> =
        notifications.associate {
            it["type"] to it["placeText"]
        }

    private fun notifyEveryPostActivity(post: Post) {
        val (actorId, recipientId, postId) = listOf(actor.id!!, recipient.id!!, post.id!!)
        val commentId = saveComment(post)
        notificationWriteService.createPostCommentNotification(actorId, recipientId, postId, commentId)
        notificationWriteService.createCommentReplyNotification(actorId, recipientId, postId, commentId)
        notificationWriteService.createPostLikeNotification(actorId, recipientId, postId)
        notificationWriteService.createCommentLikeNotification(actorId, recipientId, postId, commentId)
        notificationWriteService.createFollowerPostNotification(actorId, listOf(recipientId), postId)
    }

    private fun notifyEveryOrganizationActivity() {
        val (actorId, recipientId, organizationId) = listOf(actor.id!!, recipient.id!!, organization.id!!)
        notificationWriteService.createOrganizationInviteNotification(actorId, listOf(recipientId), organizationId)
        notificationWriteService.createOrganizationJoinRequestedNotification(actorId, listOf(recipientId), organizationId)
        notificationWriteService.createOrganizationJoinApprovedNotification(actorId, recipientId, organizationId)
        notificationWriteService.createPostDeletedByAdminNotification(actorId, recipientId, organizationId, UUID.randomUUID())
        notificationWriteService.createSeriesDeletedByAdminNotification(actorId, recipientId, organizationId, UUID.randomUUID())
    }

    private fun notifyReply(post: Post) {
        notificationWriteService.createCommentReplyNotification(actor.id!!, recipient.id!!, post.id!!, saveComment(post))
    }

    private fun savePost(
        author: User = this.author,
        organizationId: UUID? = null,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
    ): Post = postRepository.save(Post(title = "글", content = "본문", author = author, organizationId = organizationId, status = status))

    private fun saveComment(post: Post): UUID = commentRepository.save(Comment(content = "댓글", post = post, author = actor)).id!!

    private companion object {
        val POST_ACTIVITY_TYPES = listOf("POST_COMMENT", "COMMENT_REPLY", "POST_LIKE", "COMMENT_LIKE", "FOLLOWER_POST")
    }
}
