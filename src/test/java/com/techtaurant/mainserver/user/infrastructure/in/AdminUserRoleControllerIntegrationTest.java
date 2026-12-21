package com.techtaurant.mainserver.user.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.techtaurant.mainserver.base.IntegrationTest;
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

@DisplayName("AdminUserRoleController 통합 테스트")
class AdminUserRoleControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User adminUser;
    private User targetUser;
    private User normalUser;
    private String adminAccessToken;
    private String userAccessToken;

    @BeforeEach
    void setUpTestData() {
        userRepository.deleteAllInBatch();

        adminUser = userRepository.save(User.builder()
                .name("관리자")
                .email("admin-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("admin-id-" + UUID.randomUUID())
                .role(UserRole.ADMIN)
                .profileImageUrl("https://example.com/admin-profile.jpg")
                .build());
        targetUser = userRepository.save(User.builder()
                .name("대상사용자")
                .email("target-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("target-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/target-profile.jpg")
                .build());
        normalUser = userRepository.save(User.builder()
                .name("일반사용자")
                .email("user-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("user-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/user-profile.jpg")
                .build());

        adminAccessToken =
                jwtTokenProvider.createAccessToken(Objects.requireNonNull(adminUser.getId()), adminUser.getRole());
        userAccessToken =
                jwtTokenProvider.createAccessToken(Objects.requireNonNull(normalUser.getId()), normalUser.getRole());
    }

    @Test
    @DisplayName("ADMIN 권한은 다른 사용자를 ADMIN으로 승격할 수 있다")
    void adminCanPromoteUserToAdmin() {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body("{\"role\":\"ADMIN\"}")
                .when()
                .patch("/admin/users/" + targetUser.getId() + "/role")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.userId", equalTo(String.valueOf(targetUser.getId())))
                .body("data.role", equalTo(UserRole.ADMIN.name()));

        User updatedUser = userRepository
                .findById(Objects.requireNonNull(targetUser.getId()))
                .orElseThrow();
        assertEquals(UserRole.ADMIN, updatedUser.getRole());
    }

    @Test
    @DisplayName("USER 권한은 관리자 역할 변경 API를 호출할 수 없다")
    void userCannotUpdateUserRole() {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, userAccessToken)
                .body("{\"role\":\"ADMIN\"}")
                .when()
                .patch("/admin/users/" + targetUser.getId() + "/role")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }
}
