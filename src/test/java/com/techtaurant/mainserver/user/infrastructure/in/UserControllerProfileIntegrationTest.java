package com.techtaurant.mainserver.user.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository;
import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.dto.UpdateUserRequest;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.enums.UserStatus;
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

@DisplayName("UserController profile 통합 테스트")
class UserControllerProfileIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserBanRepository userBanRepository;

    @Autowired
    private UserFollowRepository userFollowRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User testUser;
    private String accessToken;

    @BeforeEach
    void setUpTestData() {
        userBanRepository.deleteAllInBatch();
        userFollowRepository.deleteAllInBatch();
        userRepository.deleteAllInBatch();
        attachmentRepository.deleteAllInBatch();

        testUser = userRepository.save(User.builder()
                .name("테스트사용자")
                .email("test-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("test-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/default-profile.jpg")
                .build());
        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(testUser.getId()), testUser.getRole());
    }

    @Test
    @DisplayName("내 이름 수정이 성공한다")
    void updateMe_name_success() {
        // given

        // when
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body(UpdateUserRequest.builder().name("새이름").build())
                .when()
                .patch("/api/users/me")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.name", equalTo("새이름"))
                .body("data.profileImageUrl", equalTo("https://example.com/default-profile.jpg"));

        // then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.name", equalTo("새이름"));
    }

    @Test
    @DisplayName("지원하지 않는 언어로 중복 닉네임 수정을 요청하면 409와 영어 중복 닉네임 에러를 반환한다")
    void updateMe_duplicateName_returnsConflictResponse() {
        // given
        userRepository.save(User.builder()
                .name("중복닉네임")
                .email("duplicate-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("duplicate-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/duplicate-profile.jpg")
                .build());

        // when & then
        given().contentType("application/json")
                .header(HttpHeaders.ACCEPT_LANGUAGE, "fr-FR")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .body(UpdateUserRequest.builder().name("중복닉네임").build())
                .when()
                .patch("/api/users/me")
                .then()
                .statusCode(HttpStatus.CONFLICT.value())
                .body("status", equalTo(UserStatus.USER_NAME_ALREADY_EXISTS.getCustomStatusCode()))
                .body("message", equalTo("This nickname is already in use"));
    }

    @Test
    @DisplayName("인증 없이 내 프로필을 조회하면 Accept-Language의 언어로 인증 필요 메시지를 반환한다")
    void getMyProfile_withoutAuthentication_returnsMessageInRequestedLanguage() {
        // when & then
        given().header(HttpHeaders.ACCEPT_LANGUAGE, "ja-JP")
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.UNAUTHORIZED.value())
                .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
                .body("message", equalTo("認証が必要です"));
    }
}
