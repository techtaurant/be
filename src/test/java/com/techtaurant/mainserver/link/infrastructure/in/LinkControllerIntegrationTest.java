package com.techtaurant.mainserver.link.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.LinkLikeLog;
import com.techtaurant.mainserver.link.infrastructure.out.LinkLikeLogRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkReadLogRepository;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

@DisplayName("LinkController 통합 테스트")
class LinkControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private UserLinkRepository userLinkRepository;

    @Autowired
    private LinkReadLogRepository linkReadLogRepository;

    @Autowired
    private LinkLikeLogRepository linkLikeLogRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User normalUser;
    private String accessToken;
    private Link firstLink;
    private Link secondLink;

    @BeforeEach
    void setUpTestData() {
        normalUser = userRepository.save(User.builder()
                .name("일반사용자")
                .email("user-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("user-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/user.png")
                .build());

        accessToken =
                jwtTokenProvider.createAccessToken(Objects.requireNonNull(normalUser.getId()), normalUser.getRole());

        firstLink = linkRepository.save(Link.builder()
                .title("Metric Review, 실행을 이끌다")
                .url("https://toss.tech/article/metric-review")
                .summary("지표 리뷰를 실행으로 연결한 사례입니다.")
                .build());

        secondLink = linkRepository.save(Link.builder()
                .title("StarRocks 운영기")
                .url("https://toss.tech/article/starrocks")
                .summary("멀티테넌트 워크로드 격리 전략을 소개합니다.")
                .build());
    }

    @Test
    @DisplayName("사용자는 링크를 저장하고 읽음 상태로 변경할 수 있다")
    void userCanSaveAndMarkLinkAsRead() {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .post("/api/links/" + firstLink.getId() + "/save")
                .then()
                .statusCode(HttpStatus.CREATED.value());

        assertNotNull(userLinkRepository.findByUserIdAndLinkId(
                Objects.requireNonNull(normalUser.getId()), Objects.requireNonNull(firstLink.getId())));

        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body("{\"isRead\": true}")
                .when()
                .post("/api/links/" + firstLink.getId() + "/read-logs")
                .then()
                .statusCode(HttpStatus.OK.value());

        assertTrue(linkReadLogRepository.existsByUserIdAndLinkId(
                Objects.requireNonNull(normalUser.getId()), Objects.requireNonNull(firstLink.getId())));
    }

    @Test
    @DisplayName("사용자는 링크 저장을 취소하고 읽음 상태를 해제할 수 있다")
    void userCanUnsaveAndUnreadLink() {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .post("/api/links/" + secondLink.getId() + "/save")
                .then()
                .statusCode(HttpStatus.CREATED.value());

        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body("{\"isRead\": true}")
                .when()
                .post("/api/links/" + secondLink.getId() + "/read-logs")
                .then()
                .statusCode(HttpStatus.OK.value());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .delete("/api/links/" + secondLink.getId() + "/save")
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());

        assertNull(userLinkRepository.findByUserIdAndLinkId(
                Objects.requireNonNull(normalUser.getId()), Objects.requireNonNull(secondLink.getId())));

        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body("{\"isRead\": false}")
                .when()
                .post("/api/links/" + secondLink.getId() + "/read-logs")
                .then()
                .statusCode(HttpStatus.OK.value());

        assertFalse(linkReadLogRepository.existsByUserIdAndLinkId(
                Objects.requireNonNull(normalUser.getId()), Objects.requireNonNull(secondLink.getId())));
    }

    @Test
    @DisplayName("사용자는 링크 좋아요를 기록하고 조회 로그는 링크 조회수를 증가시킨다")
    void userCanRecordLikeAndViewCountForLink() {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body("{\"likeStatus\": \"LIKE\"}")
                .when()
                .post("/api/links/" + firstLink.getId() + "/like")
                .then()
                .statusCode(HttpStatus.OK.value());

        LinkLikeLog likeLog = linkLikeLogRepository.findByLinkIdAndUserId(
                Objects.requireNonNull(firstLink.getId()), Objects.requireNonNull(normalUser.getId()));
        assertNotNull(likeLog);
        assertTrue(Objects.requireNonNull(likeLog).getIsLiked());

        given().header("User-Agent", "RestAssured")
                .when()
                .post("/open-api/links/" + firstLink.getId() + "/view-logs")
                .then()
                .statusCode(HttpStatus.OK.value());

        given().header("User-Agent", "RestAssured")
                .when()
                .post("/open-api/links/" + firstLink.getId() + "/view-logs")
                .then()
                .statusCode(HttpStatus.OK.value());

        Link link = linkRepository
                .findById(Objects.requireNonNull(firstLink.getId()))
                .orElseThrow();
        assertEquals(1L, link.getLikeCount());
        assertEquals(2L, link.getViewCount());
    }
}
