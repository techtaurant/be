package com.techtaurant.mainserver.comment.infrastructure.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.comment.dto.CommentListResponse;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentLikeLogRepository;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserBan;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.restassured.RestAssured;
import io.restassured.common.mapper.TypeRef;
import io.restassured.response.Response;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Calendar;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("댓글 목록 조회 API")
class CommentReadControllerTest extends IntegrationTest {
    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private CommentLikeLogRepository commentLikeLogRepository;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserBanRepository userBanRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User testUser;
    private User blockedUser;
    private Post testPost;
    private List<Comment> parentComments;
    private String accessToken;

    @BeforeEach
    void setup() {
        userBanRepository.deleteAllInBatch();
        testUser = userRepository.save(User.builder()
                .name("Test User")
                .email("test@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("test-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/profile.jpg")
                .build());
        blockedUser = userRepository.save(User.builder()
                .name("Blocked User")
                .email("blocked@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("blocked-id-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/blocked-profile.jpg")
                .build());
        accessToken = jwtTokenProvider.createAccessToken(Objects.requireNonNull(testUser.getId()), testUser.getRole());

        // Given: 테스트 게시물 생성
        testPost = postRepository.save(Post.builder()
                .title("Test Post")
                .content("Test Content")
                .author(testUser)
                .build());

        // Given: 다양한 통계를 가진 테스트 댓글 생성
        parentComments = createTestComments();
    }

    @Nested
    @DisplayName("부모 댓글 정렬 기준별 검증")
    class ParentCommentSortTypeTest {
        @Test
        @DisplayName("LATEST - 최신순으로 정렬된 부모 댓글이 로딩되어야 한다")
        void whenSortByLatest_thenCommentsOrderedByCreatedAtDesc() {
            // When: 최신순 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("sort", "LATEST")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 최신 댓글부터 순서대로 정렬되어 있어야 함
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 가장 최신 댓글이 먼저 와야 함 (1일 전 생성된 댓글)
            assertEquals(parentComments.get(2).getId(), content.get(0).getId(), "가장 최신 댓글이 첫 번째여야 함");
            assertEquals(parentComments.get(1).getId(), content.get(1).getId());
            assertEquals(parentComments.get(0).getId(), content.get(2).getId(), "가장 오래된 댓글이 마지막이어야 함");
        }

        @Test
        @DisplayName("LIKE - 좋아요수 기준으로 정렬된 부모 댓글이 로딩되어야 한다")
        void whenSortByLike_thenCommentsOrderedByLikeCountDesc() {
            // When: 좋아요수 기준 정렬 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("sort", "LIKE")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 좋아요수가 높은 순서대로 정렬되어 있어야 함
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 좋아요수가 내림차순으로 정렬되어야 함
            assertTrue(content.get(0).getLikeCount() >= content.get(1).getLikeCount(), "좋아요수 기준 내림차순 정렬되어야 함");
            assertTrue(content.get(1).getLikeCount() >= content.get(2).getLikeCount(), "좋아요수 기준 내림차순 정렬되어야 함");

            // 좋아요수가 50인 댓글이 가장 먼저 와야 함
            assertEquals(50L, content.get(0).getLikeCount(), "좋아요수 50인 댓글이 첫 번째여야 함");
            assertEquals(25L, content.get(1).getLikeCount());
            assertEquals(5L, content.get(2).getLikeCount());
        }

        @Test
        @DisplayName("REPLY - 답글수 기준으로 정렬된 부모 댓글이 로딩되어야 한다")
        void whenSortByReply_thenCommentsOrderedByReplyCountDesc() {
            // When: 답글수 기준 정렬 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("sort", "REPLY")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 답글수가 높은 순서대로 정렬되어 있어야 함
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 답글수가 내림차순으로 정렬되어야 함
            assertTrue(content.get(0).getReplyCount() >= content.get(1).getReplyCount(), "답글수 기준 내림차순 정렬되어야 함");
            assertTrue(content.get(1).getReplyCount() >= content.get(2).getReplyCount(), "답글수 기준 내림차순 정렬되어야 함");

            // 답글수가 20인 댓글이 가장 먼저 와야 함
            assertEquals(20L, content.get(0).getReplyCount(), "답글수 20인 댓글이 첫 번째여야 함");
            assertEquals(10L, content.get(1).getReplyCount());
            assertEquals(2L, content.get(2).getReplyCount());
        }
    }

    @Nested
    @DisplayName("대댓글 정렬 기준별 검증")
    class ReplySortTypeTest {
        private Comment parentComment;
        private List<Comment> replies;

        @BeforeEach
        void setupReplies() {
            // Given: 대댓글 테스트용 부모 댓글 가져오기
            parentComment = parentComments.get(0);

            // Given: 다양한 통계를 가진 대댓글 생성
            replies = createTestReplies(parentComment);
        }

        @Test
        @DisplayName("LATEST - 최신순으로 정렬된 대댓글이 로딩되어야 한다")
        void whenSortByLatest_thenRepliesOrderedByCreatedAtDesc() {
            // When: 최신순 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("sort", "LATEST")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/" + parentComment.getId() + "/replies")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 최신 대댓글부터 순서대로 정렬되어 있어야 함
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 가장 최신 대댓글이 먼저 와야 함
            assertEquals(replies.get(2).getId(), content.get(0).getId(), "가장 최신 대댓글이 첫 번째여야 함");
            assertEquals(replies.get(1).getId(), content.get(1).getId());
            assertEquals(replies.get(0).getId(), content.get(2).getId(), "가장 오래된 대댓글이 마지막이어야 함");
        }

        @Test
        @DisplayName("LIKE - 좋아요수 기준으로 정렬된 대댓글이 로딩되어야 한다")
        void whenSortByLike_thenRepliesOrderedByLikeCountDesc() {
            // When: 좋아요수 기준 정렬 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("sort", "LIKE")
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/" + parentComment.getId() + "/replies")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 좋아요수가 높은 순서대로 정렬되어 있어야 함
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());

            // 좋아요수가 내림차순으로 정렬되어야 함
            assertTrue(content.get(0).getLikeCount() >= content.get(1).getLikeCount(), "좋아요수 기준 내림차순 정렬되어야 함");
            assertTrue(content.get(1).getLikeCount() >= content.get(2).getLikeCount(), "좋아요수 기준 내림차순 정렬되어야 함");
        }
    }

    @Nested
    @DisplayName("페이지네이션 검증")
    class PaginationTest {
        @Test
        @DisplayName("첫 페이지 조회 시 nextCursor가 반환되어야 한다")
        void whenGetFirstPage_thenNextCursorReturned() {
            // When: 첫 페이지 조회 (size=1로 다음 페이지가 있도록 설정)
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("size", 1)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 다음 페이지가 있으면 nextCursor가 반환되어야 함
            assertTrue(Objects.requireNonNull(response.getData()).getHasNext(), "다음 페이지가 있어야 함");
            assertNotNull(Objects.requireNonNull(response.getData()).getNextCursor(), "nextCursor가 반환되어야 함");
            assertEquals(1, Objects.requireNonNull(response.getData()).getSize());
        }

        @Test
        @DisplayName("마지막 페이지 조회 시 nextCursor가 null이어야 한다")
        void whenGetLastPage_thenNextCursorIsNull() {
            // When: 충분한 크기로 모든 데이터를 한 번에 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("size", 100)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 마지막 페이지이므로 nextCursor가 null이어야 함
            assertTrue(!Objects.requireNonNull(response.getData()).getHasNext(), "다음 페이지가 없어야 함");
            assertEquals(null, Objects.requireNonNull(response.getData()).getNextCursor(), "nextCursor가 null이어야 함");
            assertEquals(3, Objects.requireNonNull(response.getData()).getSize());
        }

        @Test
        @DisplayName("커서를 이용한 다음 페이지 조회가 정확해야 한다")
        void whenGetCommentsWithCursor_thenNextPageLoaded() {
            // When: 첫 페이지 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> firstPageResponse = RestAssured.given()
                    .queryParam("size", 1)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            UUID firstPageCommentId = Objects.requireNonNull(firstPageResponse.getData())
                    .getContent()
                    .get(0)
                    .getId();
            String cursor = Objects.requireNonNull(firstPageResponse.getData()).getNextCursor();

            // When: 커서를 이용해 다음 페이지 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> secondPageResponse = RestAssured.given()
                    .queryParam("cursor", cursor)
                    .queryParam("size", 1)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 다음 페이지의 댓글이 첫 번째와 달라야 함
            UUID secondPageCommentId = Objects.requireNonNull(secondPageResponse.getData())
                    .getContent()
                    .get(0)
                    .getId();
            assertEquals(1, Objects.requireNonNull(secondPageResponse.getData()).getSize());
            assertTrue(!Objects.equals(firstPageCommentId, secondPageCommentId), "다음 페이지의 댓글이 달라야 함");
        }
    }

    @Test
    @DisplayName("로그인 사용자가 차단한 작성자의 댓글은 마스킹되고 isBanned=true로 반환된다")
    void getParentComments_masksBannedAuthorComment() {
        // Given
        Comment blockedComment = commentRepository.save(Comment.builder()
                .content("차단된 댓글 내용")
                .post(testPost)
                .author(blockedUser)
                .parent(null)
                .depth(0)
                .build());
        userBanRepository.save(
                UserBan.builder().user(testUser).bannedUser(blockedUser).build());

        // When
        ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("sort", "LATEST")
                .queryParam("size", 10)
                .when()
                .get("/open-api/comments/posts/" + testPost.getId())
                .then()
                .statusCode(200)
                .extract()
                .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

        // Then
        CommentListResponse maskedComment = Objects.requireNonNull(response.getData()).getContent().stream()
                .filter(comment -> Objects.equals(comment.getId(), blockedComment.getId()))
                .findFirst()
                .orElseThrow();
        assertTrue(maskedComment.getIsBanned());
        assertTrue(maskedComment.getAuthorName().startsWith("banned_"));
        assertEquals(13, maskedComment.getAuthorName().length());
        assertTrue(maskedComment.getContent().startsWith("banned_"));
        assertEquals(13, maskedComment.getContent().length());
        assertEquals(null, maskedComment.getAuthorProfileImageUrl());
        assertTrue(!Objects.equals(maskedComment.getAuthorId(), blockedUser.getId()));
    }

    @Test
    @DisplayName("부모 댓글 목록은 잘못된 커서가 전달되면 빈 페이지를 반환한다")
    void getParentComments_withMalformedCursor_returnsEmptyPage() {
        // when
        Response response = RestAssured.given()
                .queryParam("cursor", "not-base64-cursor")
                .queryParam("size", 10)
                .when()
                .get("/open-api/comments/posts/" + testPost.getId())
                .then()
                .statusCode(200)
                .extract()
                .response();

        // then
        assertThat(response.jsonPath().<Object>getList("data.content")).isEmpty();
        assertThat(response.jsonPath().getBoolean("data.hasNext")).isFalse();
        assertThat(response.jsonPath().getInt("data.size")).isZero();
    }

    @Test
    @DisplayName("대댓글 목록은 잘못된 커서가 전달되면 빈 페이지를 반환한다")
    void getReplies_withMalformedCursor_returnsEmptyPage() {
        // given
        Comment parentComment = parentComments.get(0);
        createTestReplies(parentComment);

        // when
        Response response = RestAssured.given()
                .queryParam("cursor", "not-base64-cursor")
                .queryParam("size", 10)
                .when()
                .get("/open-api/comments/" + parentComment.getId() + "/replies")
                .then()
                .statusCode(200)
                .extract()
                .response();

        // then
        assertThat(response.jsonPath().<Object>getList("data.content")).isEmpty();
        assertThat(response.jsonPath().getBoolean("data.hasNext")).isFalse();
        assertThat(response.jsonPath().getInt("data.size")).isZero();
    }

    @Test
    @DisplayName("댓글 사용자 상태는 좋아요 상태와 차단 여부를 댓글 ID 순서대로 반환한다")
    void getCommentViewerStates_returnsLikeStatusAndBanStateInRequestOrder() {
        // given
        Comment likedComment = parentComments.get(0);
        Comment blockedComment = commentRepository.save(Comment.builder()
                .content("차단된 댓글 내용")
                .post(testPost)
                .author(blockedUser)
                .parent(null)
                .depth(0)
                .build());
        commentLikeLogRepository.save(CommentLikeLog.builder()
                .comment(likedComment)
                .user(testUser)
                .isLiked(true)
                .build());
        userBanRepository.save(
                UserBan.builder().user(testUser).bannedUser(blockedUser).build());

        // when
        Response response = RestAssured.given()
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
                .queryParam("commentIds", blockedComment.getId(), likedComment.getId())
                .when()
                .get("/api/comments/me/states")
                .then()
                .statusCode(200)
                .extract()
                .response();

        // then
        assertThat(response.jsonPath().<String>getList("data.commentId"))
                .containsExactly(String.valueOf(blockedComment.getId()), String.valueOf(likedComment.getId()));
        assertThat(response.jsonPath()
                        .getString("data.find { it.commentId == '" + blockedComment.getId() + "' }.likeStatus"))
                .isEqualTo("NONE");
        assertThat(response.jsonPath()
                        .getBoolean("data.find { it.commentId == '" + blockedComment.getId() + "' }.isBanned"))
                .isTrue();
        assertThat(response.jsonPath()
                        .getString("data.find { it.commentId == '" + likedComment.getId() + "' }.likeStatus"))
                .isEqualTo("LIKE");
        assertThat(response.jsonPath()
                        .getBoolean("data.find { it.commentId == '" + likedComment.getId() + "' }.isBanned"))
                .isFalse();
    }

    @Nested
    @DisplayName("기본 댓글 조회 검증")
    class BasicCommentLoadingTest {
        @Test
        @DisplayName("댓글 기본 정보가 올바르게 로딩되어야 한다")
        void whenGetComments_thenCommentDataLoadedCorrectly() {
            // When: 댓글 목록 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 댓글의 기본 정보가 올바르게 로드되어야 함
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            CommentListResponse firstComment = content.get(0);

            assertNotNull(firstComment.getId());
            assertNotNull(firstComment.getContent());
            assertNotNull(firstComment.getAuthorName());
            assertNotNull(firstComment.getCreatedAt());
            assertEquals("Test User", firstComment.getAuthorName(), "작성자 이름이 올바르게 로드되어야 함");
            assertEquals(0, firstComment.getDepth(), "부모 댓글의 depth는 0이어야 함");
        }

        @Test
        @DisplayName("통계 정보(좋아요, 답글)가 올바르게 로딩되어야 한다")
        void whenGetComments_thenStatsDataLoadedCorrectly() {
            // When: 댓글 목록 조회
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // Then: 통계 정보가 올바르게 로드되어야 함
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            for (CommentListResponse comment : content) {
                assertTrue(comment.getLikeCount() >= 0, "좋아요수는 음수가 아니어야 함");
                assertTrue(comment.getReplyCount() >= 0, "답글수는 음수가 아니어야 함");
            }
        }

        @Test
        @DisplayName("삭제된 부모 댓글도 목록 조회 결과에 포함되어야 한다")
        void whenGetParentComments_thenDeletedCommentIncluded() throws Exception {
            // given
            Comment deletedComment = parentComments.get(0);
            deletedComment.setContent(sha256(deletedComment.getContent()));
            deletedComment.setDeletedAt(Instant.now());
            commentRepository.save(deletedComment);

            // when
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/posts/" + testPost.getId())
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // then
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());
            CommentListResponse foundDeletedComment = content.stream()
                    .filter(comment -> Objects.equals(comment.getId(), deletedComment.getId()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(foundDeletedComment, "삭제된 댓글도 조회 결과에 포함되어야 함");
            assertTrue(foundDeletedComment.getIsDeleted(), "삭제된 댓글은 isDeleted=true여야 함");
            assertEquals(deletedComment.getContent(), foundDeletedComment.getContent());
        }

        @Test
        @DisplayName("삭제된 대댓글도 목록 조회 결과에 포함되어야 한다")
        void whenGetReplies_thenDeletedReplyIncluded() throws Exception {
            // given
            Comment parentComment = parentComments.get(0);
            List<Comment> replies = createTestReplies(parentComment);
            Comment deletedReply = replies.get(0);
            deletedReply.setContent(sha256(deletedReply.getContent()));
            deletedReply.setDeletedAt(Instant.now());
            commentRepository.save(deletedReply);

            // when
            ApiResponse<CursorPageResponse<CommentListResponse>> response = RestAssured.given()
                    .queryParam("size", 10)
                    .when()
                    .get("/open-api/comments/" + parentComment.getId() + "/replies")
                    .then()
                    .statusCode(200)
                    .extract()
                    .as(new TypeRef<ApiResponse<CursorPageResponse<CommentListResponse>>>() {});

            // then
            List<CommentListResponse> content =
                    Objects.requireNonNull(response.getData()).getContent();
            assertEquals(3, content.size());
            CommentListResponse foundDeletedReply = content.stream()
                    .filter(reply -> Objects.equals(reply.getId(), deletedReply.getId()))
                    .findFirst()
                    .orElse(null);
            assertNotNull(foundDeletedReply, "삭제된 대댓글도 조회 결과에 포함되어야 함");
            assertTrue(foundDeletedReply.getIsDeleted(), "삭제된 대댓글은 isDeleted=true여야 함");
            assertEquals(deletedReply.getContent(), foundDeletedReply.getContent());
        }
    }

    /**
     * 테스트용 부모 댓글 생성 헬퍼 메서드
     *
     * 3개의 댓글을 생성하되, 각각 다른 통계값과 생성 시간을 가짐
     * - 댓글 1: 10일 전, 좋아요 5, 답글 2
     * - 댓글 2: 5일 전, 좋아요 25, 답글 10
     * - 댓글 3: 1일 전, 좋아요 50, 답글 20
     */
    private List<Comment> createTestComments() {
        // 댓글 1: 10일 전
        Calendar comment1Calendar = Calendar.getInstance();
        comment1Calendar.add(Calendar.DAY_OF_YEAR, -10);
        Instant comment1CreatedAt = comment1Calendar.toInstant();
        Comment comment1 = Comment.builder()
                .content("Comment 1 - 10 days ago")
                .post(testPost)
                .author(testUser)
                .depth(0)
                .likeCount(5L)
                .replyCount(2L)
                .build();
        comment1.setCreatedAt(comment1CreatedAt);

        // 댓글 2: 5일 전
        Calendar comment2Calendar = Calendar.getInstance();
        comment2Calendar.add(Calendar.DAY_OF_YEAR, -5);
        Instant comment2CreatedAt = comment2Calendar.toInstant();
        Comment comment2 = Comment.builder()
                .content("Comment 2 - 5 days ago")
                .post(testPost)
                .author(testUser)
                .depth(0)
                .likeCount(25L)
                .replyCount(10L)
                .build();
        comment2.setCreatedAt(comment2CreatedAt);

        // 댓글 3: 1일 전
        Calendar comment3Calendar = Calendar.getInstance();
        comment3Calendar.add(Calendar.DAY_OF_YEAR, -1);
        Instant comment3CreatedAt = comment3Calendar.toInstant();
        Comment comment3 = Comment.builder()
                .content("Comment 3 - 1 day ago")
                .post(testPost)
                .author(testUser)
                .depth(0)
                .likeCount(50L)
                .replyCount(20L)
                .build();
        comment3.setCreatedAt(comment3CreatedAt);

        return commentRepository.saveAll(List.of(comment1, comment2, comment3));
    }

    /**
     * 테스트용 대댓글 생성 헬퍼 메서드
     *
     * 3개의 대댓글을 생성하되, 각각 다른 통계값과 생성 시간을 가짐
     * - 대댓글 1: 9일 전, 좋아요 3, 답글 0
     * - 대댓글 2: 4일 전, 좋아요 15, 답글 0
     * - 대댓글 3: 12시간 전, 좋아요 30, 답글 0
     */
    private List<Comment> createTestReplies(Comment parent) {
        // 대댓글 1: 9일 전
        Calendar reply1Calendar = Calendar.getInstance();
        reply1Calendar.add(Calendar.DAY_OF_YEAR, -9);
        Instant reply1CreatedAt = reply1Calendar.toInstant();
        Comment reply1 = Comment.builder()
                .content("Reply 1 - 9 days ago")
                .post(testPost)
                .author(testUser)
                .parent(parent)
                .depth(1)
                .likeCount(3L)
                .replyCount(0L)
                .build();
        reply1.setCreatedAt(reply1CreatedAt);

        // 대댓글 2: 4일 전
        Calendar reply2Calendar = Calendar.getInstance();
        reply2Calendar.add(Calendar.DAY_OF_YEAR, -4);
        Instant reply2CreatedAt = reply2Calendar.toInstant();
        Comment reply2 = Comment.builder()
                .content("Reply 2 - 4 days ago")
                .post(testPost)
                .author(testUser)
                .parent(parent)
                .depth(1)
                .likeCount(15L)
                .replyCount(0L)
                .build();
        reply2.setCreatedAt(reply2CreatedAt);

        // 대댓글 3: 12시간 전
        Calendar reply3Calendar = Calendar.getInstance();
        reply3Calendar.add(Calendar.HOUR_OF_DAY, -12);
        Instant reply3CreatedAt = reply3Calendar.toInstant();
        Comment reply3 = Comment.builder()
                .content("Reply 3 - 12 hours ago")
                .post(testPost)
                .author(testUser)
                .parent(parent)
                .depth(1)
                .likeCount(30L)
                .replyCount(0L)
                .build();
        reply3.setCreatedAt(reply3CreatedAt);

        return commentRepository.saveAll(List.of(reply1, reply2, reply3));
    }

    private String sha256(String content) throws NoSuchAlgorithmException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8));
        StringBuilder hexDigest = new StringBuilder();
        for (byte digestByte : digest) {
            hexDigest.append(String.format("%02x", digestByte));
        }
        return hexDigest.toString();
    }
}
