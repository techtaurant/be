package com.techtaurant.mainserver.notification.infrastructure.in;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("알림 API")
class NotificationControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationRecipientRepository notificationRecipientRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User currentUser;
    private User actorUser;
    private User otherUser;
    private String accessToken;

    @BeforeEach
    void setup() {
        currentUser = createUser("current-user");
        actorUser = createUser("actor-user");
        otherUser = createUser("other-user");
        accessToken =
                jwtTokenProvider.createAccessToken(Objects.requireNonNull(currentUser.getId()), currentUser.getRole());
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - 최신순으로 정렬되고 알림 썸네일은 payloadHtml과 별도 필드로 반환된다")
    void getMyNotifications_returnsLatestFirstWithReadStateAndArguments() {
        Post publishedPost = createPost(actorUser, "동적 payload 게시물");
        CreatedNotification olderNotification = createNotification(
                currentUser,
                actorUser,
                NotificationType.FOLLOWER_POST,
                Instant.parse("2026-04-24T01:00:00Z"),
                Instant.parse("2026-04-24T01:10:00Z"),
                NotificationTargetType.POST,
                Objects.requireNonNull(publishedPost.getId()));
        CreatedNotification newerNotification = createNotification(
                currentUser, actorUser, NotificationType.FOLLOW, Instant.parse("2026-04-24T02:00:00Z"));
        createNotification(otherUser, actorUser, NotificationType.FOLLOWER_POST, Instant.parse("2026-04-24T03:00:00Z"));

        JsonPath response = RestAssured.given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("size", 10)
                .when()
                .get("/api/notifications")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();

        assertEquals(200, response.getInt("status"));
        assertEquals(2, response.getInt("data.size"));
        assertEquals(2, response.<Object>getList("data.content").size());
        assertEquals(newerNotification.notificationId().toString(), response.getString("data.content[0].id"));
        assertEquals("FOLLOW", response.getString("data.content[0].type"));
        assertEquals(false, response.getBoolean("data.content[0].isRead"));
        assertNull(response.getString("data.content[0].readAt"));
        assertFalse(response.getString("data.content[0].payloadHtml").contains("<img"));
        assertEquals("https://example.com/actor-user.png", response.getString("data.content[0].thumbnailUrl"));
        assertEquals(1, response.<Object>getList("data.content[0].arguments").size());
        assertEquals("USER", response.getString("data.content[0].arguments[0].targetType"));
        assertEquals(String.valueOf(actorUser.getId()), response.getString("data.content[0].arguments[0].targetId"));
        assertEquals(olderNotification.notificationId().toString(), response.getString("data.content[1].id"));
        assertEquals(true, response.getBoolean("data.content[1].isRead"));
        assertNotNull(response.getString("data.content[1].readAt"));
        assertFalse(response.getString("data.content[1].payloadHtml").contains("<img"));
        assertTrue(response.getString("data.content[1].thumbnailUrl").contains("/static/images/post-thumbnail.png"));
        assertTrue(response.getString("data.content[1].payloadHtml").contains("동적 payload 게시물"));
    }

    @Test
    @DisplayName("내 알림 목록 조회 성공 - nextCursor로 다음 페이지를 이어서 조회할 수 있다")
    void getMyNotifications_withCursor_returnsNextPage() {
        CreatedNotification oldestNotification = createNotification(
                currentUser, actorUser, NotificationType.FOLLOW, Instant.parse("2026-04-24T01:00:00Z"));
        createNotification(
                currentUser, actorUser, NotificationType.POST_COMMENT, Instant.parse("2026-04-24T02:00:00Z"));
        createNotification(
                currentUser, actorUser, NotificationType.FOLLOWER_POST, Instant.parse("2026-04-24T03:00:00Z"));

        JsonPath firstPage = RestAssured.given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("size", 2)
                .when()
                .get("/api/notifications")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();

        String nextCursor = firstPage.getString("data.nextCursor");
        assertNotNull(nextCursor);
        assertEquals(true, firstPage.getBoolean("data.hasNext"));
        assertEquals(2, firstPage.getInt("data.size"));

        JsonPath secondPage = RestAssured.given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("size", 2)
                .queryParam("cursor", nextCursor)
                .when()
                .get("/api/notifications")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();

        assertEquals(1, secondPage.getInt("data.size"));
        assertEquals(false, secondPage.getBoolean("data.hasNext"));
        assertEquals(oldestNotification.notificationId().toString(), secondPage.getString("data.content[0].id"));
    }

    @Test
    @DisplayName("내 안읽은 알림 수 조회 성공 - 내 미읽음 알림만 카운트한다")
    void getMyUnreadNotificationCount_returnsOnlyMyUnreadCount() {
        createNotification(currentUser, actorUser, NotificationType.FOLLOW, Instant.parse("2026-04-24T01:00:00Z"));
        createNotification(
                currentUser, actorUser, NotificationType.POST_COMMENT, Instant.parse("2026-04-24T02:00:00Z"));
        createNotification(
                currentUser,
                actorUser,
                NotificationType.FOLLOWER_POST,
                Instant.parse("2026-04-24T03:00:00Z"),
                Instant.parse("2026-04-24T03:10:00Z"),
                null,
                null);
        createNotification(otherUser, actorUser, NotificationType.FOLLOW, Instant.parse("2026-04-24T04:00:00Z"));

        JsonPath response = RestAssured.given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .get("/api/notifications/unread-count")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();

        assertEquals(200, response.getInt("status"));
        assertEquals(2, response.getInt("data.unreadCount"));
    }

    @Test
    @DisplayName("알림 다건 읽음 처리 성공 - 내 미읽음 알림만 읽음 처리되고 타인 알림 ID는 무시된다")
    void markNotificationsRead_marksOnlyOwnedUnreadNotifications() {
        CreatedNotification unreadNotification = createNotification(
                currentUser, actorUser, NotificationType.FOLLOW, Instant.parse("2026-04-24T01:00:00Z"));
        CreatedNotification alreadyReadNotification = createNotification(
                currentUser,
                actorUser,
                NotificationType.POST_COMMENT,
                Instant.parse("2026-04-24T02:00:00Z"),
                Instant.parse("2026-04-24T02:10:00Z"),
                null,
                null);
        CreatedNotification otherUsersNotification = createNotification(
                otherUser, actorUser, NotificationType.FOLLOWER_POST, Instant.parse("2026-04-24T03:00:00Z"));

        JsonPath response = RestAssured.given()
                .contentType(ContentType.JSON)
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body(Map.of(
                        "notificationIds",
                        List.of(
                                unreadNotification.notificationId(),
                                alreadyReadNotification.notificationId(),
                                otherUsersNotification.notificationId())))
                .when()
                .patch("/api/notifications/read")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath();

        NotificationRecipient updatedUnreadRecipient = notificationRecipientRepository
                .findById(unreadNotification.recipientId())
                .orElseThrow();
        NotificationRecipient unchangedReadRecipient = notificationRecipientRepository
                .findById(alreadyReadNotification.recipientId())
                .orElseThrow();
        NotificationRecipient untouchedOtherRecipient = notificationRecipientRepository
                .findById(otherUsersNotification.recipientId())
                .orElseThrow();

        assertEquals(200, response.getInt("status"));
        assertEquals(1, response.<Object>getList("data.notifications").size());
        assertEquals(unreadNotification.notificationId().toString(), response.getString("data.notifications[0].id"));
        assertEquals(true, response.getBoolean("data.notifications[0].isRead"));
        assertNotNull(response.getString("data.notifications[0].readAt"));

        assertNotNull(updatedUnreadRecipient.getReadAt());
        assertNotNull(unchangedReadRecipient.getReadAt());
        assertNull(untouchedOtherRecipient.getReadAt());
    }

    @Test
    @DisplayName("내 알림 목록 조회 실패 - 인증 없이 요청하면 401을 반환한다")
    void getMyNotifications_withoutAuthentication_returns401() {
        RestAssured.given()
                .queryParam("size", 10)
                .when()
                .get("/api/notifications")
                .then()
                .statusCode(401);
    }

    @Test
    @DisplayName("내 안읽은 알림 수 조회 실패 - 인증 없이 요청하면 401을 반환한다")
    void getMyUnreadNotificationCount_withoutAuthentication_returns401() {
        RestAssured.given().when().get("/api/notifications/unread-count").then().statusCode(401);
    }

    @Test
    @DisplayName("알림 다건 읽음 처리 실패 - 인증 없이 요청하면 401을 반환한다")
    void markNotificationsRead_withoutAuthentication_returns401() {
        RestAssured.given()
                .contentType(ContentType.JSON)
                .body(Map.of("notificationIds", List.of(UUID.randomUUID())))
                .when()
                .patch("/api/notifications/read")
                .then()
                .statusCode(401);
    }

    private User createUser(String namePrefix) {
        return userRepository.save(User.builder()
                .name(namePrefix + "-" + UUID.randomUUID())
                .email(namePrefix + "-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier(namePrefix + "-identifier-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/" + namePrefix + ".png")
                .build());
    }

    private Post createPost(User author, String title) {
        return postRepository.save(
                Post.builder().title(title).content("<p>본문</p>").author(author).build());
    }

    private CreatedNotification createNotification(
            User recipient, User actor, NotificationType type, Instant createdAt) {
        return createNotification(recipient, actor, type, createdAt, null, null, null);
    }

    private CreatedNotification createNotification(
            User recipient,
            User actor,
            NotificationType type,
            Instant createdAt,
            Instant readAt,
            NotificationTargetType targetType,
            UUID targetId) {
        Notification notification = Notification.builder().type(type).build();

        notification.addArgument(NotificationArgument.builder()
                .notification(notification)
                .targetType(NotificationTargetType.USER)
                .targetId(Objects.requireNonNull(actor.getId()))
                .build());
        if (targetType != null && targetId != null) {
            notification.addArgument(NotificationArgument.builder()
                    .notification(notification)
                    .targetType(targetType)
                    .targetId(targetId)
                    .build());
        }
        notification.addRecipient(NotificationRecipient.builder()
                .notification(notification)
                .recipientUser(recipient)
                .readAt(readAt)
                .build());

        Notification savedNotification = notificationRepository.save(notification);
        NotificationRecipient savedRecipient = singleElement(savedNotification.getRecipients());
        Instant createdAtDate = createdAt;

        savedNotification.setCreatedAt(createdAtDate);
        savedNotification.setUpdatedAt(createdAtDate);
        savedRecipient.setCreatedAt(createdAtDate);
        savedRecipient.setUpdatedAt(createdAtDate);
        savedRecipient.setReadAt(readAt);

        notificationRepository.save(savedNotification);
        notificationRecipientRepository.save(savedRecipient);

        return new CreatedNotification(
                Objects.requireNonNull(savedNotification.getId()), Objects.requireNonNull(savedRecipient.getId()));
    }

    // Kotlin의 single()처럼 원소가 정확히 하나일 때만 그 원소를 돌려주고, 아니면 같은 종류의 예외를 던진다.
    private static <T> T singleElement(List<T> elements) {
        if (elements.isEmpty()) {
            throw new NoSuchElementException("List is empty.");
        }
        if (elements.size() > 1) {
            throw new IllegalArgumentException("List has more than one element.");
        }
        return elements.get(0);
    }

    private record CreatedNotification(UUID notificationId, UUID recipientId) {}
}
