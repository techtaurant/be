package com.techtaurant.mainserver.user.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.techtaurant.mainserver.attachment.application.S3StorageService;
import com.techtaurant.mainserver.attachment.entity.Attachment;
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType;
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus;
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository;
import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.entity.UserLink;
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository;
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserToken;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserTokenRepository;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@DisplayName("AdminCompanyController 통합 테스트")
class AdminCompanyControllerIntegrationTest extends IntegrationTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserTokenRepository userTokenRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private LinkRepository linkRepository;

    @Autowired
    private UserLinkRepository userLinkRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private S3StorageService s3StorageService;

    private User adminUser;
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
    @DisplayName("ADMIN 권한은 회사를 COMPANY 사용자로 등록할 수 있다")
    void adminCanCreateCompanyUser() {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body(
                        """
                        {
                          "name": "토스",
                          "email": "contact@toss.im",
                          "profileImageUrl": "https://static.toss.im/logo.png"
                        }""")
                .when()
                .post("/admin/companies")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .body("data.name", equalTo("토스"))
                .body("data.email", equalTo("contact@toss.im"))
                .body("data.profileImageUrl", equalTo("https://static.toss.im/logo.png"));

        User savedCompany = userRepository.findAll().stream()
                .filter(user -> user.getName().equals("토스"))
                .findFirst()
                .orElseThrow();

        assertEquals(UserRole.COMPANY, savedCompany.getRole());
        assertEquals(OAuthProvider.SYSTEM, savedCompany.getProvider());
    }

    @Test
    @DisplayName("USER 권한은 회사 등록 API를 호출할 수 없다")
    void userCannotCreateCompanyUser() {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, userAccessToken)
                .body(
                        """
                        {
                          "name": "토스",
                          "email": "contact@toss.im"
                        }""")
                .when()
                .post("/admin/companies")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    @Test
    @DisplayName("ADMIN 권한은 등록된 회사 목록만 조회할 수 있다")
    void adminCanGetCompanies() {
        userRepository.save(User.builder()
                .name("당근")
                .email("hello@daangn.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-daangn")
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/daangn.png")
                .build());
        userRepository.save(User.builder()
                .name("토스")
                .email("contact@toss.im")
                .provider(OAuthProvider.SYSTEM)
                .identifier("company-toss")
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/toss.png")
                .build());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .get("/admin/companies")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data", hasSize(2))
                .body("data[0].name", equalTo("당근"))
                .body("data[1].name", equalTo("토스"));
    }

    @Test
    @DisplayName("ADMIN 권한은 회사 봇 영구 토큰을 발급하고 DB에 저장할 수 있다")
    void adminCanCreateCompanyPermanentToken() {
        // Given
        User companyUser = saveCompanyUser("토스", "company-toss");

        // When
        String token = given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body(
                        """
                        {
                          "name": "토스 기술블로그 수집 봇"
                        }""")
                .when()
                .post("/admin/companies/" + companyUser.getId() + "/tokens")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .body("data.id", notNullValue())
                .body("data.userId", equalTo(String.valueOf(companyUser.getId())))
                .body("data.name", equalTo("토스 기술블로그 수집 봇"))
                .body("data.token", notNullValue())
                .body("data.permanent", equalTo(true))
                .body("data.expiredAt", nullValue())
                .extract()
                .path("data.token");

        // Then
        UserToken savedToken = singleElement(userTokenRepository.findAll());
        String payloadJson = decodeJwtPayload(token);

        assertEquals(companyUser.getId(), savedToken.getUser().getId());
        assertEquals("토스 기술블로그 수집 봇", savedToken.getName());
        assertEquals(jwtTokenProvider.hashToken(token), savedToken.getTokenHash());
        assertTrue(payloadJson.contains("\"permanent\":true"));
        assertFalse(payloadJson.contains("\"exp\""));
    }

    @Test
    @DisplayName("회사 봇 영구 토큰을 재발급하면 기존 토큰은 삭제되고 새 토큰만 남는다")
    void creatingCompanyPermanentTokenAgainReplacesExistingToken() {
        // Given
        User companyUser = saveCompanyUser("토스", "company-toss");
        String firstToken = createCompanyToken(Objects.requireNonNull(companyUser.getId()), "첫 번째 수집 봇");

        // When
        String secondToken = createCompanyToken(Objects.requireNonNull(companyUser.getId()), "두 번째 수집 봇");

        // Then
        UserToken savedToken = singleElement(userTokenRepository.findAll());
        assertEquals(companyUser.getId(), savedToken.getUser().getId());
        assertEquals("두 번째 수집 봇", savedToken.getName());
        assertEquals(jwtTokenProvider.hashToken(secondToken), savedToken.getTokenHash());
        assertFalse(firstToken.equals(secondToken));

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, firstToken)
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.UNAUTHORIZED.value());

        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, secondToken)
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.id", equalTo(String.valueOf(companyUser.getId())));
    }

    @Test
    @DisplayName("DB에 저장된 회사 봇 영구 토큰은 사용자 API 인증에 사용할 수 있다")
    void registeredCompanyPermanentTokenCanAuthenticate() {
        // Given
        User companyUser = saveCompanyUser("토스", "company-toss");
        String token = createCompanyToken(Objects.requireNonNull(companyUser.getId()));

        // When & Then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, token)
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.id", equalTo(String.valueOf(companyUser.getId())))
                .body("data.name", equalTo("토스"));
    }

    @Test
    @DisplayName("ADMIN 권한은 회사 사용자를 삭제하며 관련 attachment, post, comment, link와 해당 link의 모든 user_links 관계를 삭제한다")
    void adminCanDeleteCompanyUserWithOwnedContentAndLinks() {
        // Given
        User companyUser = saveCompanyUser("토스", "company-toss");
        User otherCompanyUser = saveCompanyUser("당근", "company-daangn");

        Attachment companyProfileAttachment = saveAttachment(
                Objects.requireNonNull(companyUser.getId()),
                AttachmentReferenceType.USER,
                "users/" + companyUser.getId() + "/profile.png");
        companyUser.setServiceProfileImageAttachmentId(companyProfileAttachment.getId());
        userRepository.saveAndFlush(companyUser);

        Post companyPost = postRepository.save(
                Post.builder().title("회사 게시물").content("본문").author(companyUser).build());
        Attachment companyPostAttachment = saveAttachment(
                Objects.requireNonNull(companyPost.getId()),
                AttachmentReferenceType.POST,
                "posts/" + companyPost.getId() + "/body.png");
        companyPost.setThumbnailImage(companyPostAttachment.getId());
        postRepository.saveAndFlush(companyPost);

        Post otherUserPost = postRepository.save(Post.builder()
                .title("일반 사용자 게시물")
                .content("본문")
                .author(normalUser)
                .build());

        Comment commentOnCompanyPost = commentRepository.save(Comment.builder()
                .content("회사 게시물의 댓글")
                .post(companyPost)
                .author(normalUser)
                .build());
        Comment companyCommentOnOtherPost = commentRepository.save(Comment.builder()
                .content("회사가 남긴 댓글")
                .post(otherUserPost)
                .author(companyUser)
                .build());

        Link companyLink = saveLink("https://tech.example.com/" + UUID.randomUUID());
        UserLink companyUserLink = userLinkRepository.save(
                UserLink.builder().user(companyUser).link(companyLink).build());
        UserLink sharedUserLink = userLinkRepository.save(
                UserLink.builder().user(otherCompanyUser).link(companyLink).build());

        Link otherCompanyLink = saveLink("https://daangn.example.com/" + UUID.randomUUID());
        UserLink remainingUserLink = userLinkRepository.save(
                UserLink.builder().user(otherCompanyUser).link(otherCompanyLink).build());

        // When
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .when()
                .delete("/admin/companies/" + companyUser.getId())
                .then()
                .statusCode(HttpStatus.NO_CONTENT.value());

        // Then
        assertFalse(userRepository.existsById(Objects.requireNonNull(companyUser.getId())));
        assertTrue(userRepository.existsById(Objects.requireNonNull(normalUser.getId())));
        assertTrue(userRepository.existsById(Objects.requireNonNull(otherCompanyUser.getId())));

        assertFalse(postRepository.existsById(Objects.requireNonNull(companyPost.getId())));
        assertTrue(postRepository.existsById(Objects.requireNonNull(otherUserPost.getId())));
        assertFalse(commentRepository.existsById(Objects.requireNonNull(commentOnCompanyPost.getId())));
        assertFalse(commentRepository.existsById(Objects.requireNonNull(companyCommentOnOtherPost.getId())));

        assertFalse(attachmentRepository.existsById(Objects.requireNonNull(companyProfileAttachment.getId())));
        assertFalse(attachmentRepository.existsById(Objects.requireNonNull(companyPostAttachment.getId())));

        assertFalse(linkRepository.existsById(Objects.requireNonNull(companyLink.getId())));
        assertFalse(userLinkRepository.existsById(Objects.requireNonNull(companyUserLink.getId())));
        assertFalse(userLinkRepository.existsById(Objects.requireNonNull(sharedUserLink.getId())));
        assertTrue(linkRepository.existsById(Objects.requireNonNull(otherCompanyLink.getId())));
        assertTrue(userLinkRepository.existsById(Objects.requireNonNull(remainingUserLink.getId())));
    }

    @Test
    @DisplayName("회사 역할이 변경되면 저장된 영구 토큰이 삭제되어 재승격 후에도 인증에 실패한다")
    void companyPermanentTokenCannotAuthenticateAfterRoleChanged() {
        // Given
        User companyUser = saveCompanyUser("토스", "company-toss");
        String token = createCompanyToken(Objects.requireNonNull(companyUser.getId()));
        assertEquals(1L, userTokenRepository.count());

        // When
        updateUserRole(Objects.requireNonNull(companyUser.getId()), UserRole.USER);
        updateUserRole(Objects.requireNonNull(companyUser.getId()), UserRole.COMPANY);

        // Then
        assertEquals(0L, userTokenRepository.count());
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, token)
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("DB에 저장되지 않은 회사 봇 영구 토큰은 인증에 실패한다")
    void unregisteredCompanyPermanentTokenCannotAuthenticate() {
        // Given
        User companyUser = saveCompanyUser("토스", "company-toss");
        String token = createCompanyToken(Objects.requireNonNull(companyUser.getId()));
        userTokenRepository.deleteAllInBatch();

        // When & Then
        given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, token)
                .when()
                .get("/api/users/me")
                .then()
                .statusCode(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    @DisplayName("USER 권한은 회사 봇 영구 토큰을 발급할 수 없다")
    void userCannotCreateCompanyPermanentToken() {
        // Given
        User companyUser = saveCompanyUser("토스", "company-toss");

        // When & Then
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, userAccessToken)
                .body(
                        """
                        {
                          "name": "토스 기술블로그 수집 봇"
                        }""")
                .when()
                .post("/admin/companies/" + companyUser.getId() + "/tokens")
                .then()
                .statusCode(HttpStatus.FORBIDDEN.value());
    }

    private User saveCompanyUser(String name, String identifier) {
        return userRepository.save(User.builder()
                .name(name)
                .email(identifier + "-" + UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.SYSTEM)
                .identifier(identifier)
                .role(UserRole.COMPANY)
                .profileImageUrl("https://example.com/" + identifier + ".png")
                .build());
    }

    private Attachment saveAttachment(UUID referenceId, AttachmentReferenceType referenceType, String objectKey) {
        return attachmentRepository.save(Attachment.builder()
                .referenceId(referenceId)
                .referenceType(referenceType)
                .objectKey(objectKey)
                .status(AttachmentStatus.CONFIRMED)
                .originalFileName(objectKey.substring(objectKey.lastIndexOf("/") + 1))
                .contentType("image/png")
                .fileSize(1024L)
                .build());
    }

    private Link saveLink(String url) {
        return linkRepository.save(
                Link.builder().title("기술 블로그").url(url).summary("요약").build());
    }

    private String createCompanyToken(UUID companyUserId) {
        return createCompanyToken(companyUserId, "토스 기술블로그 수집 봇");
    }

    private String createCompanyToken(UUID companyUserId, String tokenName) {
        String token = given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body("{\n  \"name\": \"" + tokenName + "\"\n}")
                .when()
                .post("/admin/companies/" + companyUserId + "/tokens")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .extract()
                .path("data.token");
        // Kotlin에서는 반환 타입이 non-null String이라 응답에 토큰이 없으면 여기서 실패했다. 같은 지점에서 실패하도록 null을 막는다.
        return Objects.requireNonNull(token);
    }

    private void updateUserRole(UUID userId, UserRole role) {
        given().contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, adminAccessToken)
                .body("{\n  \"role\": \"" + role.name() + "\"\n}")
                .when()
                .patch("/admin/users/" + userId + "/role")
                .then()
                .statusCode(HttpStatus.OK.value())
                .body("data.role", equalTo(role.name()));
    }

    private String decodeJwtPayload(String token) {
        String payload = token.split(Pattern.quote("."), -1)[1];
        return new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8);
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
