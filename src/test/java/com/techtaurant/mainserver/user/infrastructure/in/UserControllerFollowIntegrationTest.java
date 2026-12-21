package com.techtaurant.mainserver.user.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserFollow;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

@DisplayName("UserController follow 통합 테스트")
class UserControllerFollowIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserFollowRepository userFollowRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationRecipientRepository notificationRecipientRepository;

    private User testUser;
    private User firstTargetUser;
    private User secondTargetUser;
    private User followerUser;
    private String accessToken;

    @BeforeEach
    void setUpTestData() {
        userFollowRepository.deleteAllInBatch();

        testUser = createUser("테스트사용자", "test");
        firstTargetUser = createUser("첫번째대상", "target1");
        secondTargetUser = createUser("두번째대상", "target2");
        followerUser = createUser("팔로워사용자", "follower");
        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(testUser.getId()), testUser.getRole());
    }

    @Test
    @DisplayName("사용자 팔로우가 성공한다")
    void follow_success() {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .post("/api/users/" + firstTargetUser.getId() + "/follow")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .body("data.userId", equalTo(String.valueOf(firstTargetUser.getId())))
                .body("data.name", equalTo(firstTargetUser.getName()));
    }

    @Test
    @DisplayName("사용자 팔로우 시 피팔로우 사용자에게 FOLLOW 알림이 생성된다")
    void follow_createsNotificationForTargetUser() {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .post("/api/users/" + firstTargetUser.getId() + "/follow")
                .then()
                .statusCode(HttpStatus.CREATED.value());

        Notification savedNotification = singleElement(notificationRepository.findAll());
        List<UUID> recipientIds =
                notificationRecipientRepository
                        .findAllByNotificationIdOrderByCreatedAtAsc(Objects.requireNonNull(savedNotification.getId()))
                        .stream()
                        .map(recipient -> recipient.getRecipientUser().getId())
                        .toList();

        assertThat(savedNotification.getType()).isEqualTo(NotificationType.FOLLOW);
        assertThat(recipientIds).containsExactly(firstTargetUser.getId());
    }

    @Test
    @DisplayName("팔로워 수와 팔로우 수 조회가 성공한다")
    void getFollowCounts_success() {
        userFollowRepository.save(UserFollow.builder()
                .follower(testUser)
                .following(firstTargetUser)
                .build());
        userFollowRepository.save(UserFollow.builder()
                .follower(firstTargetUser)
                .following(secondTargetUser)
                .build());
        userFollowRepository.save(UserFollow.builder()
                .follower(followerUser)
                .following(firstTargetUser)
                .build());

        given().when()
                .get("/open-api/users/" + firstTargetUser.getId() + "/follow-counts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.followerCount", equalTo(2))
                .body("data.followingCount", equalTo(1));
    }

    @Test
    @DisplayName("팔로잉 목록 조회가 성공한다")
    void getFollowings_success() {
        userFollowRepository.save(UserFollow.builder()
                .follower(testUser)
                .following(firstTargetUser)
                .build());
        userFollowRepository.save(UserFollow.builder()
                .follower(testUser)
                .following(secondTargetUser)
                .build());

        given().when()
                .get("/open-api/users/" + testUser.getId() + "/followings")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(2))
                .body(
                        "data.userId",
                        hasItems(String.valueOf(firstTargetUser.getId()), String.valueOf(secondTargetUser.getId())));
    }

    @Test
    @DisplayName("팔로워 목록 조회가 성공한다")
    void getFollowers_success() {
        userFollowRepository.save(UserFollow.builder()
                .follower(testUser)
                .following(firstTargetUser)
                .build());
        userFollowRepository.save(UserFollow.builder()
                .follower(followerUser)
                .following(firstTargetUser)
                .build());

        given().when()
                .get("/open-api/users/" + firstTargetUser.getId() + "/followers")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(2))
                .body("data.userId", hasItems(String.valueOf(testUser.getId()), String.valueOf(followerUser.getId())));
    }

    @Test
    @DisplayName("팔로우 취소가 성공한다")
    void unfollow_success() {
        userFollowRepository.save(UserFollow.builder()
                .follower(testUser)
                .following(firstTargetUser)
                .build());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .delete("/api/users/" + firstTargetUser.getId() + "/follow")
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());

        given().when()
                .get("/open-api/users/" + testUser.getId() + "/follow-counts")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.followerCount", equalTo(0))
                .body("data.followingCount", equalTo(0));
    }

    private User createUser(String name, String emailPrefix) {
        return userRepository.save(User.builder()
                .name(name)
                .email(emailPrefix + "-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier(emailPrefix + "-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/" + emailPrefix + ".jpg")
                .build());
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
}
