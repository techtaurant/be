package com.techtaurant.mainserver.notification.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.notification.application.NotificationWriteService
import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.path.json.JsonPath
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.SoftAssertions.assertSoftly
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@DisplayName("알림 API")
class NotificationControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var notificationRepository: NotificationRepository

    @Autowired
    private lateinit var notificationRecipientRepository: NotificationRecipientRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var notificationWriteService: NotificationWriteService

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var currentUser: User
    private lateinit var actorUser: User
    private lateinit var otherUser: User
    private lateinit var accessToken: String

    @BeforeEach
    fun setup() {
        currentUser = createUser("current-user")
        actorUser = createUser("actor-user")
        otherUser = createUser("other-user")
        accessToken = jwtTokenProvider.createAccessToken(currentUser.id!!, currentUser.role)
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - 최신순으로 정렬되고 알림 썸네일은 payloadHtml과 별도 필드로 반환된다")
    fun getMyNotifications_returnsLatestFirstWithReadStateAndArguments() {
        val publishedPost = createPost(actorUser, "동적 payload 게시물")
        val olderNotification =
            createNotification(
                recipient = currentUser,
                actor = actorUser,
                type = NotificationType.FOLLOWER_POST,
                createdAt = Instant.parse("2026-04-24T01:00:00Z"),
                readAt = Instant.parse("2026-04-24T01:10:00Z"),
                targetType = NotificationTargetType.POST,
                targetId = publishedPost.id!!,
            )
        val newerNotification =
            createNotification(
                recipient = currentUser,
                actor = actorUser,
                type = NotificationType.FOLLOW,
                createdAt = Instant.parse("2026-04-24T02:00:00Z"),
            )
        createNotification(
            recipient = otherUser,
            actor = actorUser,
            type = NotificationType.FOLLOWER_POST,
            createdAt = Instant.parse("2026-04-24T03:00:00Z"),
        )

        val response =
            RestAssured
                .given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("size", 10)
                .`when`()
                .get("/api/notifications")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()

        assertEquals(200, response.getInt("status"))
        assertEquals(2, response.getInt("data.size"))
        assertEquals(2, response.getList<Any>("data.content").size)
        assertEquals(newerNotification.notificationId.toString(), response.getString("data.content[0].id"))
        assertEquals("FOLLOW", response.getString("data.content[0].type"))
        assertEquals(false, response.getBoolean("data.content[0].isRead"))
        assertNull(response.getString("data.content[0].readAt"))
        assertFalse(response.getString("data.content[0].payloadHtml").contains("<img"))
        assertEquals("https://example.com/actor-user.png", response.getString("data.content[0].thumbnailUrl"))
        assertEquals(1, response.getList<Any>("data.content[0].arguments").size)
        assertEquals("USER", response.getString("data.content[0].arguments[0].targetType"))
        assertEquals(actorUser.id.toString(), response.getString("data.content[0].arguments[0].targetId"))
        assertEquals(olderNotification.notificationId.toString(), response.getString("data.content[1].id"))
        assertEquals(true, response.getBoolean("data.content[1].isRead"))
        assertNotNull(response.getString("data.content[1].readAt"))
        assertFalse(response.getString("data.content[1].payloadHtml").contains("<img"))
        assertTrue(response.getString("data.content[1].thumbnailUrl").contains("/static/images/post-thumbnail.png"))
        assertTrue(response.getString("data.content[1].payloadHtml").contains("동적 payload 게시물"))
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - nextCursor로 다음 페이지를 이어서 조회할 수 있다")
    fun getMyNotifications_withCursor_returnsNextPage() {
        val oldestNotification =
            createNotification(
                recipient = currentUser,
                actor = actorUser,
                type = NotificationType.FOLLOW,
                createdAt = Instant.parse("2026-04-24T01:00:00Z"),
            )
        createNotification(
            recipient = currentUser,
            actor = actorUser,
            type = NotificationType.POST_COMMENT,
            createdAt = Instant.parse("2026-04-24T02:00:00Z"),
        )
        createNotification(
            recipient = currentUser,
            actor = actorUser,
            type = NotificationType.FOLLOWER_POST,
            createdAt = Instant.parse("2026-04-24T03:00:00Z"),
        )

        val firstPage =
            RestAssured
                .given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("size", 2)
                .`when`()
                .get("/api/notifications")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()

        val nextCursor = firstPage.getString("data.nextCursor")
        assertNotNull(nextCursor)
        assertEquals(true, firstPage.getBoolean("data.hasNext"))
        assertEquals(2, firstPage.getInt("data.size"))

        val secondPage =
            RestAssured
                .given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("size", 2)
                .queryParam("cursor", nextCursor)
                .`when`()
                .get("/api/notifications")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()

        assertEquals(1, secondPage.getInt("data.size"))
        assertEquals(false, secondPage.getBoolean("data.hasNext"))
        assertEquals(oldestNotification.notificationId.toString(), secondPage.getString("data.content[0].id"))
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - category를 고르면 그 분류의 알림만 분류 이름과 함께 반환된다")
    fun getMyNotifications_withCategory_returnsOnlyNotificationsInCategory() {
        // Given
        createUnreadNotification(currentUser, NotificationType.POST_COMMENT)
        val postLikeNotification = createUnreadNotification(currentUser, NotificationType.POST_LIKE)
        createUnreadNotification(currentUser, NotificationType.FOLLOW)

        // When
        val response = requestMyNotifications("category" to "LIKE")

        // Then
        assertThat(response.getList<String>("data.content.id")).containsExactly(postLikeNotification.notificationId.toString())
        assertThat(response.getList<String>("data.content.category")).containsExactly("LIKE")
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - 고른 분류를 nextCursor로 이어 조회해도 알림이 빠지거나 겹치지 않는다")
    fun getMyNotifications_withCategoryAndCursor_returnsEveryNotificationInCategoryOnce() {
        // Given
        val createdNotifications =
            (1..30).map { order ->
                val type = if (order % 6 == 0) NotificationType.POST_LIKE else NotificationType.FOLLOW
                type to createUnreadNotification(currentUser, type)
            }
        val latestFollowNotificationIds =
            createdNotifications
                .filter { (type, _) -> type == NotificationType.FOLLOW }
                .map { (_, notification) -> notification.notificationId.toString() }
                .reversed()

        // When
        val firstPage = requestMyNotifications("category" to "FOLLOW", "size" to 20)
        val secondPage =
            requestMyNotifications("category" to "FOLLOW", "size" to 20, "cursor" to firstPage.getString("data.nextCursor"))

        // Then
        assertThat(latestFollowNotificationIds).hasSize(25)
        assertThat(firstPage.getList<String>("data.content.id")).isEqualTo(latestFollowNotificationIds.take(20))
        assertThat(firstPage.getBoolean("data.hasNext")).isTrue()
        assertThat(secondPage.getList<String>("data.content.id")).isEqualTo(latestFollowNotificationIds.drop(20))
        assertThat(secondPage.getBoolean("data.hasNext")).isFalse()
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - 아직 속한 알림 종류가 없는 분류를 고르면 빈 목록을 반환한다")
    fun getMyNotifications_withCategoryWithoutTypes_returnsEmptyPage() {
        // Given
        createUnreadNotification(currentUser, NotificationType.POST_LIKE)
        createUnreadNotification(currentUser, NotificationType.FOLLOW)

        // When
        val response = requestMyNotifications("category" to "REPOST")

        // Then
        assertThat(response.getList<Any>("data.content")).isEmpty()
        assertThat(response.getBoolean("data.hasNext")).isFalse()
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - 이 버전이 모르는 종류의 알림이 DB에 있어도 아는 종류의 알림을 반환한다")
    fun getMyNotifications_withTypeAddedByNewerVersion_returnsOnlyKnownTypes() {
        // Given
        val knownNotification = createUnreadNotification(currentUser, NotificationType.FOLLOW)
        val unknownNotification = createUnreadNotification(currentUser, NotificationType.FOLLOW)
        jdbcTemplate.execute("ALTER TYPE notification_type ADD VALUE 'ADDED_BY_NEWER_VERSION'")
        try {
            jdbcTemplate.update(
                "UPDATE notifications SET type = 'ADDED_BY_NEWER_VERSION' WHERE id = ?",
                unknownNotification.notificationId,
            )

            // When
            val response = requestMyNotifications()

            // Then
            assertThat(response.getList<String>("data.content.id")).containsExactly(knownNotification.notificationId.toString())
        } finally {
            // PostgreSQL에는 ENUM 값을 지우는 문법이 없고, 남겨 두면 같은 DB를 쓰는 ENUM 값 검사 테스트가 실패한다.
            jdbcTemplate.execute("TRUNCATE TABLE notifications CASCADE")
            jdbcTemplate.update("DELETE FROM pg_enum WHERE enumlabel = 'ADDED_BY_NEWER_VERSION'")
        }
    }

    @Test
    @DisplayName("차단한 사람의 알림 숨기기 - 차단하기 전에 온 알림도 목록과 안읽은 알림 수에서 빠지고 다른 사람의 알림만 남는다")
    fun getMyNotifications_withBannedActor_hidesBannedActorsNotificationsFromListAndUnreadCount() {
        // Given
        createUnreadNotification(currentUser, NotificationType.POST_COMMENT, actor = actorUser)
        createUnreadNotification(currentUser, NotificationType.ORGANIZATION_INVITE, actor = actorUser)
        val otherUsersNotification = createUnreadNotification(currentUser, NotificationType.POST_LIKE, actor = otherUser)
        banUser(user = currentUser, targetUser = actorUser)

        // When
        val notifications = requestMyNotifications()
        val unreadCount = requestUnreadCount(currentUser)

        // Then
        assertSoftly { softly ->
            softly.assertThat(notifications.getList<String>("data.content.id"))
                .containsExactly(otherUsersNotification.notificationId.toString())
            softly.assertThat(unreadCount).isEqualTo(1)
        }
    }

    @Test
    @DisplayName("차단한 사람의 알림 숨기기 - 차단을 풀면 숨겨졌던 알림이 목록과 안읽은 알림 수에 다시 나타난다")
    fun getMyNotifications_afterUnban_returnsHiddenNotificationsAgain() {
        // Given
        val bannedUsersNotifications =
            listOf(NotificationType.POST_COMMENT, NotificationType.ORGANIZATION_INVITE)
                .map { type -> createUnreadNotification(currentUser, type, actor = actorUser) }
        val otherUsersNotification = createUnreadNotification(currentUser, NotificationType.POST_LIKE, actor = otherUser)
        banUser(user = currentUser, targetUser = actorUser)
        val notificationsDuringBan = requestMyNotifications()

        // When
        unbanUser(user = currentUser, targetUser = actorUser)

        // Then
        val latestNotificationIds =
            (bannedUsersNotifications + otherUsersNotification).map { it.notificationId.toString() }.reversed()
        assertThat(notificationsDuringBan.getList<String>("data.content.id"))
            .containsExactly(otherUsersNotification.notificationId.toString())
        assertThat(requestMyNotifications().getList<String>("data.content.id")).isEqualTo(latestNotificationIds)
        assertThat(requestUnreadCount(currentUser)).isEqualTo(3)
    }

    @Test
    @DisplayName("차단한 사람의 알림 숨기기 - 차단한 사람의 알림이 섞여 있어도 첫 쪽이 size만큼 채워지고 나머지가 이어서 조회된다")
    fun getMyNotifications_withBannedActorAndCursor_fillsPageWithVisibleNotifications() {
        // Given
        val createdNotifications =
            (1..30).map { order ->
                val actor = if (order % 6 == 0) actorUser else otherUser
                actor to createUnreadNotification(currentUser, NotificationType.FOLLOW, actor = actor)
            }
        val latestVisibleNotificationIds =
            createdNotifications
                .filter { (actor, _) -> actor == otherUser }
                .map { (_, notification) -> notification.notificationId.toString() }
                .reversed()
        banUser(user = currentUser, targetUser = actorUser)

        // When
        val firstPage = requestMyNotifications("size" to 20)
        val secondPage = requestMyNotifications("size" to 20, "cursor" to firstPage.getString("data.nextCursor"))

        // Then
        assertThat(latestVisibleNotificationIds).hasSize(25)
        assertThat(firstPage.getList<String>("data.content.id")).isEqualTo(latestVisibleNotificationIds.take(20))
        assertThat(firstPage.getBoolean("data.hasNext")).isTrue()
        assertThat(secondPage.getList<String>("data.content.id")).isEqualTo(latestVisibleNotificationIds.drop(20))
        assertThat(secondPage.getBoolean("data.hasNext")).isFalse()
    }

    @Test
    @DisplayName("차단한 사람의 알림 숨기기 - 나를 차단한 사람이 내 글을 추천한 알림은 그대로 보인다")
    fun getMyNotifications_withActorWhoBannedMe_keepsNotificationVisible() {
        // Given
        val myPost = createPost(currentUser, "추천받은 게시물")
        val postLikeNotification =
            createNotification(
                recipient = currentUser,
                actor = actorUser,
                type = NotificationType.POST_LIKE,
                createdAt = Instant.now(),
                targetType = NotificationTargetType.POST,
                targetId = myPost.id!!,
            )
        banUser(user = actorUser, targetUser = currentUser)

        // When
        val notifications = requestMyNotifications()
        val unreadCount = requestUnreadCount(currentUser)

        // Then
        assertThat(notifications.getList<String>("data.content.id"))
            .containsExactly(postLikeNotification.notificationId.toString())
        assertThat(unreadCount).isEqualTo(1)
    }

    @Test
    @DisplayName("내 안읽은 알림 수 조회 성공 - 내 미읽음 알림만 카운트한다")
    fun getMyUnreadNotificationCount_returnsOnlyMyUnreadCount() {
        createNotification(
            recipient = currentUser,
            actor = actorUser,
            type = NotificationType.FOLLOW,
            createdAt = Instant.parse("2026-04-24T01:00:00Z"),
        )
        createNotification(
            recipient = currentUser,
            actor = actorUser,
            type = NotificationType.POST_COMMENT,
            createdAt = Instant.parse("2026-04-24T02:00:00Z"),
        )
        createNotification(
            recipient = currentUser,
            actor = actorUser,
            type = NotificationType.FOLLOWER_POST,
            createdAt = Instant.parse("2026-04-24T03:00:00Z"),
            readAt = Instant.parse("2026-04-24T03:10:00Z"),
        )
        createNotification(
            recipient = otherUser,
            actor = actorUser,
            type = NotificationType.FOLLOW,
            createdAt = Instant.parse("2026-04-24T04:00:00Z"),
        )

        val response =
            RestAssured
                .given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .`when`()
                .get("/api/notifications/unread-count")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()

        assertEquals(200, response.getInt("status"))
        assertEquals(2, response.getInt("data.unreadCount"))
    }

    @Test
    @DisplayName("알림 다건 읽음 처리 성공 - 내 미읽음 알림만 읽음 처리되고 타인 알림 ID는 무시된다")
    fun markNotificationsRead_marksOnlyOwnedUnreadNotifications() {
        val unreadNotification =
            createNotification(
                recipient = currentUser,
                actor = actorUser,
                type = NotificationType.FOLLOW,
                createdAt = Instant.parse("2026-04-24T01:00:00Z"),
            )
        val alreadyReadNotification =
            createNotification(
                recipient = currentUser,
                actor = actorUser,
                type = NotificationType.POST_COMMENT,
                createdAt = Instant.parse("2026-04-24T02:00:00Z"),
                readAt = Instant.parse("2026-04-24T02:10:00Z"),
            )
        val otherUsersNotification =
            createNotification(
                recipient = otherUser,
                actor = actorUser,
                type = NotificationType.FOLLOWER_POST,
                createdAt = Instant.parse("2026-04-24T03:00:00Z"),
            )

        val response =
            RestAssured
                .given()
                .contentType(ContentType.JSON)
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body(
                    mapOf(
                        "notificationIds" to
                            listOf(
                                unreadNotification.notificationId,
                                alreadyReadNotification.notificationId,
                                otherUsersNotification.notificationId,
                            ),
                    ),
                )
                .`when`()
                .patch("/api/notifications/read")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()

        val updatedUnreadRecipient = notificationRecipientRepository.findById(unreadNotification.recipientId).orElseThrow()
        val unchangedReadRecipient = notificationRecipientRepository.findById(alreadyReadNotification.recipientId).orElseThrow()
        val untouchedOtherRecipient = notificationRecipientRepository.findById(otherUsersNotification.recipientId).orElseThrow()

        assertEquals(200, response.getInt("status"))
        assertEquals(1, response.getList<Any>("data.notifications").size)
        assertEquals(unreadNotification.notificationId.toString(), response.getString("data.notifications[0].id"))
        assertEquals(true, response.getBoolean("data.notifications[0].isRead"))
        assertNotNull(response.getString("data.notifications[0].readAt"))

        assertNotNull(updatedUnreadRecipient.readAt)
        assertNotNull(unchangedReadRecipient.readAt)
        assertNull(untouchedOtherRecipient.readAt)
    }

    @Test
    @DisplayName("알림 모두 읽음 처리 성공 - 안읽은 알림이 모두 응답의 readAt으로 읽음 처리되고 이미 읽은 알림의 읽음 시각은 그대로다")
    fun markAllNotificationsRead_withUnreadAndReadNotifications_marksOnlyUnreadNotifications() {
        // Given
        val alreadyReadAt = "2026-04-24T02:10:00Z"
        val alreadyReadNotification =
            createNotification(
                recipient = currentUser,
                actor = actorUser,
                type = NotificationType.POST_COMMENT,
                createdAt = Instant.parse("2026-04-24T02:00:00Z"),
                readAt = Instant.parse(alreadyReadAt),
            )
        val unreadNotifications = (1..25).map { createUnreadNotification(currentUser, NotificationType.FOLLOW) }

        // When
        val response = requestMarkAllNotificationsRead()

        // Then
        val readAt = response.getString("data.readAt")
        val notifications = requestMyNotifications("size" to 100)
        val readAtByNotificationId =
            notifications.getList<String>("data.content.id").zip(notifications.getList<String?>("data.content.readAt")).toMap()
        val expectedReadAtByNotificationId =
            unreadNotifications.associate { it.notificationId.toString() to readAt } +
                (alreadyReadNotification.notificationId.toString() to alreadyReadAt)

        assertThat(readAt).isNotNull()
        assertThat(requestUnreadCount(currentUser)).isZero()
        assertThat(readAtByNotificationId).isEqualTo(expectedReadAtByNotificationId)
    }

    @Test
    @DisplayName("알림 모두 읽음 처리 성공 - 다른 사용자의 안읽은 알림 수는 그대로다")
    fun markAllNotificationsRead_withOtherUsersUnreadNotifications_keepsOtherUsersUnreadCount() {
        // Given
        createUnreadNotification(currentUser, NotificationType.FOLLOW)
        repeat(2) { createUnreadNotification(otherUser, NotificationType.FOLLOW) }

        // When
        requestMarkAllNotificationsRead()

        // Then
        assertThat(requestUnreadCount(currentUser)).isZero()
        assertThat(requestUnreadCount(otherUser)).isEqualTo(2)
    }

    @Test
    @DisplayName("알림 모두 읽음 처리 성공 - 차단한 사람의 숨겨진 알림도 읽음 처리되어 차단을 풀어도 안읽은 알림 수가 늘지 않는다")
    fun markAllNotificationsRead_withBannedActor_marksHiddenNotificationsRead() {
        // Given
        repeat(2) { createUnreadNotification(currentUser, NotificationType.FOLLOW, actor = actorUser) }
        banUser(user = currentUser, targetUser = actorUser)

        // When
        requestMarkAllNotificationsRead()
        unbanUser(user = currentUser, targetUser = actorUser)

        // Then
        assertThat(requestUnreadCount(currentUser)).isZero()
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - 관리자 삭제 알림은 삭제된 콘텐츠가 글인지 시리즈인지에 따라 조직 이름과 관리자 이름이 담긴 문구로 보인다")
    fun getMyNotifications_rendersContentDeletedByAdminNotifications() {
        val organization = organizationRepository.saveTestOrganization()
        val deletedPostId = UUID.randomUUID()
        val deletedSeriesId = UUID.randomUUID()
        notificationWriteService.createPostDeletedByAdminNotification(
            actorUserId = actorUser.id!!,
            recipientUserId = currentUser.id!!,
            organizationId = organization.id!!,
            postId = deletedPostId,
        )
        notificationWriteService.createSeriesDeletedByAdminNotification(
            actorUserId = actorUser.id!!,
            recipientUserId = currentUser.id!!,
            organizationId = organization.id!!,
            seriesId = deletedSeriesId,
        )

        val response =
            RestAssured
                .given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .header("Accept-Language", "ko")
                .`when`()
                .get("/api/notifications")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()

        val adminDeletePrefix = "<div><span><strong>${organization.name}</strong> 조직의 관리자 <strong>${actorUser.name}</strong>님이 회원님의"
        assertThat(response.getList<String>("data.content.type")).containsOnly("CONTENT_DELETED_BY_ADMIN")
        assertThat(response.getString("data.content.find { it.arguments.targetType.contains('POST') }.payloadHtml"))
            .isEqualTo("$adminDeletePrefix 글을 삭제했습니다.</span></div>")
        assertThat(response.getString("data.content.find { it.arguments.targetType.contains('SERIES') }.payloadHtml"))
            .isEqualTo("$adminDeletePrefix 시리즈를 삭제했습니다.</span></div>")
        assertThat(response.getList<String>("data.content.find { it.arguments.targetType.contains('SERIES') }.arguments.targetId"))
            .containsExactlyInAnyOrder(actorUser.id.toString(), organization.id.toString(), deletedSeriesId.toString())
    }

    @Test
    @DisplayName("내 알림 목록 조회 실패 - 인증 없이 요청하면 401을 반환한다")
    fun getMyNotifications_withoutAuthentication_returns401() {
        RestAssured
            .given()
            .queryParam("size", 10)
            .`when`()
            .get("/api/notifications")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("내 안읽은 알림 수 조회 실패 - 인증 없이 요청하면 401을 반환한다")
    fun getMyUnreadNotificationCount_withoutAuthentication_returns401() {
        RestAssured
            .given()
            .`when`()
            .get("/api/notifications/unread-count")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("알림 다건 읽음 처리 실패 - 인증 없이 요청하면 401을 반환한다")
    fun markNotificationsRead_withoutAuthentication_returns401() {
        RestAssured
            .given()
            .contentType(ContentType.JSON)
            .body(mapOf("notificationIds" to listOf(UUID.randomUUID())))
            .`when`()
            .patch("/api/notifications/read")
            .then()
            .statusCode(401)
    }

    @Test
    @DisplayName("알림 모두 읽음 처리 실패 - 인증 없이 요청하면 401과 업무 코드 3008을 반환한다")
    fun markAllNotificationsRead_withoutAuthentication_returnsAuthenticationRequired() {
        // When
        val response = jwtTokenProvider.requestAs(null).patch("/api/notifications/read-all")

        // Then
        assertThat(response.statusCode).isEqualTo(401)
        assertThat(response.jsonPath().getInt("status")).isEqualTo(3008)
    }

    private fun requestMyNotifications(vararg queryParams: Pair<String, Any>): JsonPath {
        val response = jwtTokenProvider.requestAs(currentUser).queryParams(queryParams.toMap()).get("/api/notifications")
        assertThat(response.statusCode).isEqualTo(200)
        return response.jsonPath()
    }

    private fun requestMarkAllNotificationsRead(): JsonPath {
        val response = jwtTokenProvider.requestAs(currentUser).patch("/api/notifications/read-all")
        assertThat(response.statusCode).isEqualTo(200)
        return response.jsonPath()
    }

    private fun requestUnreadCount(user: User): Int {
        val response = jwtTokenProvider.requestAs(user).get("/api/notifications/unread-count")
        assertThat(response.statusCode).isEqualTo(200)
        return response.jsonPath().getInt("data.unreadCount")
    }

    private fun createUnreadNotification(
        recipient: User,
        type: NotificationType,
        actor: User = actorUser,
    ): CreatedNotification = createNotification(recipient = recipient, actor = actor, type = type, createdAt = Instant.now())

    private fun banUser(
        user: User,
        targetUser: User,
    ) {
        val response = jwtTokenProvider.requestAs(user).post("/api/users/${targetUser.id}/ban")
        assertThat(response.statusCode).isEqualTo(201)
    }

    private fun unbanUser(
        user: User,
        targetUser: User,
    ) {
        val response = jwtTokenProvider.requestAs(user).delete("/api/users/${targetUser.id}/ban")
        assertThat(response.statusCode).isEqualTo(204)
    }

    private fun createUser(namePrefix: String): User =
        userRepository.save(
            User(
                name = "$namePrefix-${UUID.randomUUID()}",
                email = "$namePrefix-${UUID.randomUUID()}@example.com",
                provider = OAuthProvider.GOOGLE,
                identifier = "$namePrefix-identifier-${UUID.randomUUID()}",
                role = UserRole.USER,
                profileImageUrl = "https://example.com/$namePrefix.png",
            ),
        )

    private fun createPost(
        author: User,
        title: String,
    ): Post =
        postRepository.save(
            Post(
                title = title,
                content = "<p>본문</p>",
                author = author,
            ),
        )

    private fun createNotification(
        recipient: User,
        actor: User,
        type: NotificationType,
        createdAt: Instant,
        readAt: Instant? = null,
        targetType: NotificationTargetType? = null,
        targetId: UUID? = null,
    ): CreatedNotification {
        val notification =
            Notification(
                type = type,
            )

        notification.addArgument(
            NotificationArgument(
                notification = notification,
                targetType = NotificationTargetType.USER,
                targetId = actor.id!!,
            ),
        )
        if (targetType != null && targetId != null) {
            notification.addArgument(
                NotificationArgument(
                    notification = notification,
                    targetType = targetType,
                    targetId = targetId,
                ),
            )
        }
        notification.addRecipient(
            NotificationRecipient(
                notification = notification,
                recipientUser = recipient,
                readAt = readAt,
            ),
        )

        val savedNotification = notificationRepository.save(notification)
        val savedRecipient = savedNotification.recipients.single()
        val createdAtDate = createdAt

        savedNotification.createdAt = createdAtDate
        savedNotification.updatedAt = createdAtDate
        savedRecipient.createdAt = createdAtDate
        savedRecipient.updatedAt = createdAtDate
        savedRecipient.readAt = readAt

        notificationRepository.save(savedNotification)
        notificationRecipientRepository.save(savedRecipient)

        return CreatedNotification(
            notificationId = savedNotification.id!!,
            recipientId = savedRecipient.id!!,
        )
    }

    private data class CreatedNotification(
        val notificationId: UUID,
        val recipientId: UUID,
    )
}
