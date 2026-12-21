package com.techtaurant.mainserver.security.config;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.security.SecurityConstants;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@DisplayName("SecurityConfig admin prefix 통합 테스트")
@Import(SecurityConfigAdminPrefixIntegrationTest.AdminTestControllerConfig.class)
class SecurityConfigAdminPrefixIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String userAccessToken;
    private String adminAccessToken;
    private UUID userId;
    private UUID adminId;

    @BeforeEach
    void setUpUsers() {
        userRepository.deleteAllInBatch();

        User user = userRepository.save(User.builder()
                .name("일반사용자")
                .email("user-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("user-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/user-profile.jpg")
                .build());
        User admin = userRepository.save(User.builder()
                .name("관리자사용자")
                .email("admin-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("admin-id-" + UUID.randomUUID())
                .role(UserRole.ADMIN)
                .profileImageUrl("https://example.com/admin-profile.jpg")
                .build());

        userId = Objects.requireNonNull(user.getId());
        adminId = Objects.requireNonNull(admin.getId());
        userAccessToken = jwtTokenProvider.createAccessToken(userId, user.getRole());
        adminAccessToken = jwtTokenProvider.createAccessToken(adminId, admin.getRole());
    }

    @Test
    @DisplayName("USER 권한은 일반 사용자 API를 호출할 수 있다")
    void userCanAccessUserApi() {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, userAccessToken)
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.id", equalTo(userId.toString()));
    }

    @Test
    @DisplayName("ADMIN 권한은 일반 사용자 API를 호출할 수 있다")
    void adminCanAccessUserApi() {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.id", equalTo(adminId.toString()));
    }

    @Test
    @DisplayName("USER 권한은 admin prefix API에 접근하면 403을 반환한다")
    void userCannotAccessAdminPrefixApi() {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, userAccessToken)
                .when()
                .get(SecurityConstants.ADMIN_API_PREFIX + "/test/ping")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    @DisplayName("ADMIN 권한은 admin prefix API 보안 검사를 통과한다")
    void adminPassesAdminPrefixSecurity() {
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get(SecurityConstants.ADMIN_API_PREFIX + "/test/ping")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("message", equalTo("pong"));
    }

    @TestConfiguration
    public static class AdminTestControllerConfig {
        @Bean
        public AdminTestController adminTestController() {
            return new AdminTestController();
        }
    }

    @RestController
    @RequestMapping(SecurityConstants.ADMIN_API_PREFIX + "/test")
    public static class AdminTestController {
        @GetMapping("/ping")
        public Map<String, String> ping() {
            return Map.of("message", "pong");
        }
    }
}
