package com.techtaurant.mainserver.user.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserBan;
import com.techtaurant.mainserver.user.entity.UserFollow;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

@DisplayName("UserController ban 통합 테스트")
class UserControllerBanIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserBanRepository userBanRepository;

    @Autowired
    private UserFollowRepository userFollowRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User testUser;
    private User targetUser;
    private String accessToken;

    @BeforeEach
    void setUpTestData() {
        userBanRepository.deleteAllInBatch();
        userFollowRepository.deleteAllInBatch();

        testUser = userRepository.save(User.builder()
                .name("테스트사용자")
                .email("test@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("test-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());
        targetUser = userRepository.save(User.builder()
                .name("차단대상")
                .email("target@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("target-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/target.jpg")
                .build());
        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(testUser.getId()), testUser.getRole());
    }

    @Test
    @DisplayName("사용자 차단이 성공한다")
    void ban_success() {
        // When & Then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .post("/api/users/" + targetUser.getId() + "/ban")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .body("data.userId", equalTo(String.valueOf(targetUser.getId())))
                .body("data.name", equalTo(targetUser.getName()));
    }

    @Test
    @DisplayName("차단 목록 조회가 성공한다")
    void getBannedUsers_success() {
        // Given
        userBanRepository.save(
                UserBan.builder().user(testUser).bannedUser(targetUser).build());

        // When & Then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .get("/api/users/me/bans")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(1))
                .body("data[0].userId", equalTo(String.valueOf(targetUser.getId())));
    }

    @Test
    @DisplayName("차단 해제가 성공한다")
    void unban_success() {
        // Given
        userBanRepository.save(
                UserBan.builder().user(testUser).bannedUser(targetUser).build());

        // When & Then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .delete("/api/users/" + targetUser.getId() + "/ban")
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());
    }

    @Test
    @DisplayName("차단 해제 후 목록이 비어있다")
    void getBannedUsers_afterUnban_returnsEmpty() {
        // Given
        userBanRepository.save(
                UserBan.builder().user(testUser).bannedUser(targetUser).build());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .delete("/api/users/" + targetUser.getId() + "/ban");

        // When & Then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .get("/api/users/me/bans")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(0));
    }

    @Test
    @DisplayName("사용자 차단 시 양방향 팔로우 관계가 자동으로 해제된다")
    void ban_removesMutualFollows() {
        userFollowRepository.save(
                UserFollow.builder().follower(testUser).following(targetUser).build());
        userFollowRepository.save(
                UserFollow.builder().follower(targetUser).following(testUser).build());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .post("/api/users/" + targetUser.getId() + "/ban")
                .then()
                .statusCode(HttpStatus.CREATED.value());

        assertNull(userFollowRepository.findByFollowerIdAndFollowingId(
                Objects.requireNonNull(testUser.getId()), Objects.requireNonNull(targetUser.getId())));
        assertNull(userFollowRepository.findByFollowerIdAndFollowingId(
                Objects.requireNonNull(targetUser.getId()), Objects.requireNonNull(testUser.getId())));
    }
}
