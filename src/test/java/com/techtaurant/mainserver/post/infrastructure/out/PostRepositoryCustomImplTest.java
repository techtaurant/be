package com.techtaurant.mainserver.post.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.post.application.PostWithSortValue;
import com.techtaurant.mainserver.post.dto.PostCursor;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostDailyStats;
import com.techtaurant.mainserver.post.entity.PostPeriod;
import com.techtaurant.mainserver.post.entity.PostSortType;
import com.techtaurant.mainserver.post.entity.Tag;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.entity.UserBan;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@ActiveProfiles("test")
class PostRepositoryCustomImplTest extends IntegrationTest {
    @Autowired
    private PostRepository postRepository;

    @Autowired
    private PostDailyStatsRepository postDailyStatsRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserBanRepository userBanRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User userA;
    private User userB;
    private Category category;

    @BeforeEach
    void setUpTestData() {
        postDailyStatsRepository.deleteAllInBatch();
        postRepository.deleteAll();
        userBanRepository.deleteAllInBatch();

        userA = userRepository.save(User.builder()
                .name("사용자A")
                .email("a@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("user-a-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/a.jpg")
                .build());
        userB = userRepository.save(User.builder()
                .name("사용자B")
                .email("b@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier("user-b-" + UUID.randomUUID())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/b.jpg")
                .build());
        category = categoryRepository.save(Category.builder()
                .user(userA)
                .name("테스트 카테고리")
                .path("테스트카테고리")
                .depth(1)
                .build());
    }

    private Post createPost(User author) {
        return createPost(author, PostStatusEnum.PUBLISHED, null, 0L, 0L, 0L);
    }

    private Post createPost(User author, PostStatusEnum status) {
        return createPost(author, status, null, 0L, 0L, 0L);
    }

    private Post createPost(User author, PostStatusEnum status, Category postCategory) {
        return createPost(author, status, postCategory, 0L, 0L, 0L);
    }

    private Post createPost(
            User author,
            PostStatusEnum status,
            Category postCategory,
            long viewCount,
            long likeCount,
            long commentCount) {
        return postRepository.save(Post.builder()
                .title("게시물")
                .content("내용")
                .author(author)
                .status(status)
                .category(postCategory)
                .viewCount(viewCount)
                .likeCount(likeCount)
                .commentCount(commentCount)
                .build());
    }

    private Post movePostCreatedAt(Post post, long daysAgo) {
        Instant createdAt = Instant.now().minus(daysAgo, ChronoUnit.DAYS);
        post.setCreatedAt(createdAt);
        post.setUpdatedAt(createdAt);
        return postRepository.saveAndFlush(post);
    }

    private PostDailyStats createDailyStats(
            Post post, long daysAgo, long viewCount, long likeCount, long commentCount) {
        return postDailyStatsRepository.save(PostDailyStats.builder()
                .post(post)
                .statDate(statDateDaysAgo(daysAgo))
                .viewCount(viewCount)
                .likeCount(likeCount)
                .commentCount(commentCount)
                .build());
    }

    private LocalDate statDateDaysAgo(long daysAgo) {
        return LocalDate.now(ZoneOffset.UTC).minusDays(daysAgo);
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

    @Nested
    @DisplayName("save 카운터 보존")
    class SaveCounterPreservation {
        @Test
        @DisplayName("save는 조회 이후 원자적으로 증가한 조회수/추천수/댓글수를 덮어쓰지 않는다")
        void save_doesNotOverwriteAtomicallyIncrementedCounters() {
            // given
            UUID postId = Objects.requireNonNull(createPost(userA).getId());
            Post stalePost = postRepository.findById(postId).orElseThrow();

            postRepository.incrementViewCount(postId);
            postRepository.incrementLikeCount(postId);
            postRepository.incrementCommentCount(postId);

            // when
            stalePost.setTitle("수정된 제목");
            postRepository.save(stalePost);

            // then
            Post reloadedPost = postRepository.findById(postId).orElseThrow();
            assertThat(reloadedPost.getTitle()).isEqualTo("수정된 제목");
            assertThat(reloadedPost.getViewCount()).isEqualTo(1L);
            assertThat(reloadedPost.getLikeCount()).isEqualTo(1L);
            assertThat(reloadedPost.getCommentCount()).isEqualTo(1L);
        }
    }

    @Nested
    @DisplayName("save 태그 동기화")
    class SaveTagSynchronization {
        @Test
        @DisplayName("태그가 그대로면 post_tags 행을 다시 쓰지 않는다")
        void save_withUnchangedTags_doesNotRewritePostTagRows() {
            // given
            Post post = createPost(userA);
            post.replaceTags(new LinkedHashSet<>(List.of(createTag("kotlin"), createTag("spring"))));
            postRepository.save(post);
            Map<UUID, String> tagRowLocationsBeforeSave =
                    fetchPostTagRowLocations(Objects.requireNonNull(post.getId()));

            // when
            post.setTitle("수정된 제목");
            postRepository.save(post);

            // then
            assertThat(fetchPostTagRowLocations(Objects.requireNonNull(post.getId())))
                    .isEqualTo(tagRowLocationsBeforeSave);
        }

        @Test
        @DisplayName("태그가 바뀌면 삭제/추가된 태그만 반영한다")
        void save_withChangedTags_appliesOnlyDelta() {
            // given
            Tag keptTag = createTag("kotlin");
            Tag removedTag = createTag("spring");
            Tag addedTag = createTag("jooq");
            Post post = createPost(userA);
            post.replaceTags(new LinkedHashSet<>(List.of(keptTag, removedTag)));
            postRepository.save(post);
            String keptTagRowLocation = fetchPostTagRowLocation(
                    Objects.requireNonNull(post.getId()), Objects.requireNonNull(keptTag.getId()));

            // when
            post.replaceTags(new LinkedHashSet<>(List.of(keptTag, addedTag)));
            postRepository.save(post);

            // then
            Post reloadedPost = postRepository
                    .findById(Objects.requireNonNull(post.getId()))
                    .orElseThrow();
            assertThat(reloadedPost.getTags())
                    .extracting("id")
                    .containsExactlyInAnyOrder(keptTag.getId(), addedTag.getId());
            assertThat(fetchPostTagRowLocation(
                            Objects.requireNonNull(post.getId()), Objects.requireNonNull(keptTag.getId())))
                    .isEqualTo(keptTagRowLocation);
        }
    }

    private Tag createTag(String name) {
        return tagRepository.save(Tag.builder().name(name).build());
    }

    /**
     * post_tags 행의 물리적 위치(ctid)를 태그별로 조회한다.
     * 행을 삭제 후 재삽입하면 ctid가 달라지므로, 저장이 태그 행을 그대로 두었는지 판별할 수 있다.
     */
    private Map<UUID, String> fetchPostTagRowLocations(UUID postId) {
        Map<UUID, String> rowLocationByTagId = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbcTemplate.queryForList(
                "SELECT tag_id, ctid::text AS row_location FROM post_tags WHERE post_id = ?", postId)) {
            rowLocationByTagId.put((UUID) Objects.requireNonNull(row.get("tag_id")), (String)
                    Objects.requireNonNull(row.get("row_location")));
        }
        return rowLocationByTagId;
    }

    private String fetchPostTagRowLocation(UUID postId, UUID tagId) {
        return requireNotNull(fetchPostTagRowLocations(postId).get(tagId));
    }

    @Nested
    @DisplayName("authorId 필터링")
    class AuthorIdFilter {
        @Test
        @DisplayName("authorId 지정 시 해당 작성자의 게시물만 반환한다")
        void findPostsWithConditions_withAuthorId_returnsOnlyAuthorPosts() {
            // given
            Post postByA = createPost(userA);
            createPost(userB);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null,
                    10,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(userA.getId()),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);

            // then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(postByA.getId());
        }

        @Test
        @DisplayName("authorId가 null이면 모든 작성자의 게시물을 반환한다")
        void findPostsWithConditions_withoutAuthorId_returnsAllPosts() {
            // given
            createPost(userA);
            createPost(userB);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);

            // then
            assertThat(result).hasSize(2);
        }
    }

    @Nested
    @DisplayName("statuses 필터링")
    class StatusesFilter {
        @Test
        @DisplayName("statuses가 null이면 PUBLISHED만 반환한다")
        void findPostsWithConditions_withoutStatuses_returnsPublishedOnly() {
            // given
            Post published = createPost(userA, PostStatusEnum.PUBLISHED);
            createPost(userA, PostStatusEnum.DRAFT);
            createPost(userA, PostStatusEnum.PRIVATE);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);

            // then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(published.getId());
        }

        @Test
        @DisplayName("모든 상태를 지정하면 전체 게시물을 반환한다")
        void findPostsWithConditions_withAllStatuses_returnsAllPosts() {
            // given
            createPost(userA, PostStatusEnum.PUBLISHED);
            createPost(userA, PostStatusEnum.DRAFT);
            createPost(userA, PostStatusEnum.PRIVATE);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null,
                    10,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    List.of(PostStatusEnum.values()),
                    null,
                    null,
                    null,
                    null,
                    null);

            // then
            assertThat(result).hasSize(3);
        }

        @Test
        @DisplayName("PUBLISHED만 지정하면 PUBLISHED 게시물만 반환한다")
        void findPostsWithConditions_withPublishedOnly_returnsPublishedPosts() {
            // given
            Post published = createPost(userA, PostStatusEnum.PUBLISHED);
            createPost(userA, PostStatusEnum.DRAFT);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null,
                    10,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    List.of(PostStatusEnum.PUBLISHED),
                    null,
                    null,
                    null,
                    null,
                    null);

            // then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(published.getId());
        }
    }

    @Nested
    @DisplayName("categoryId 필터링")
    class CategoryIdFilter {
        @Test
        @DisplayName("categoryId 지정 시 해당 카테고리의 게시물만 반환한다")
        void findPostsWithConditions_withCategoryId_returnsOnlyCategoryPosts() {
            // given
            Post categorizedPost = createPost(userA, PostStatusEnum.PUBLISHED, category);
            createPost(userA);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null,
                    10,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    null,
                    Objects.requireNonNull(category.getId()),
                    null,
                    null,
                    null,
                    null);

            // then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(categorizedPost.getId());
        }

        @Test
        @DisplayName("categoryId가 null이면 모든 카테고리의 게시물을 반환한다")
        void findPostsWithConditions_withoutCategoryId_returnsAllPosts() {
            // given
            createPost(userA, PostStatusEnum.PUBLISHED, category);
            createPost(userA);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);

            // then
            assertThat(result).hasSize(2);
        }
    }

    @Nested
    @DisplayName("복합 필터링")
    class CombinedFilter {
        @Test
        @DisplayName("authorId + statuses + categoryId를 함께 적용하면 교집합 결과를 반환한다")
        void findPostsWithConditions_combinedFilters_returnsIntersection() {
            // given
            Post target = createPost(userA, PostStatusEnum.PUBLISHED, category);
            createPost(userA, PostStatusEnum.DRAFT, category);
            createPost(userB, PostStatusEnum.PUBLISHED, category);
            createPost(userA, PostStatusEnum.PUBLISHED);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null,
                    10,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    Objects.requireNonNull(userA.getId()),
                    List.of(PostStatusEnum.PUBLISHED),
                    Objects.requireNonNull(category.getId()),
                    null,
                    null,
                    null,
                    null);

            // then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(target.getId());
        }
    }

    @Nested
    @DisplayName("기간 통계 랭킹")
    class PeriodStatsRanking {
        @Test
        @DisplayName("댓글순 기간 랭킹은 게시물 작성일이 아니라 기간 내 일별 댓글 집계 합계로 정렬하고 필터링한다")
        void findPostsWithConditions_commentPeriodRanking_usesRecentDailyStatsInsteadOfPostCreatedAt() {
            // given
            Post oldPostWithTodayComments = movePostCreatedAt(createPost(userA), 500L);
            createDailyStats(oldPostWithTodayComments, 0L, 0L, 0L, 5L);

            Post oldPostWithRecentComments = movePostCreatedAt(createPost(userA), 400L);
            createDailyStats(oldPostWithRecentComments, 3L, 0L, 0L, 2L);

            Post recentPostWithoutStats = createPost(userA);
            Post oldPostWithStaleComments = movePostCreatedAt(createPost(userA), 300L);
            createDailyStats(oldPostWithStaleComments, 31L, 0L, 0L, 99L);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.MONTH, PostSortType.COMMENT, null, null, null, null, null, null, null);

            // then
            assertThat(result)
                    .extracting("id")
                    .containsExactly(oldPostWithTodayComments.getId(), oldPostWithRecentComments.getId());
            assertThat(result)
                    .extracting("id")
                    .doesNotContain(recentPostWithoutStats.getId(), oldPostWithStaleComments.getId());
        }

        @Test
        @DisplayName("조회순 전체 랭킹도 post 누적값이 아니라 일별 집계 전체 합계로 정렬한다")
        void findPostsWithConditions_viewAllStatsRanking_usesDailyStatsTotalSum() {
            // given
            Post postWithMoreDailyStats =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 1L, 0L, 0L), 500L);
            createDailyStats(postWithMoreDailyStats, 100L, 7L, 0L, 0L);

            Post postWithFewerDailyStats =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 100L, 0L, 0L), 400L);
            createDailyStats(postWithFewerDailyStats, 1L, 3L, 0L, 0L);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.ALL, PostSortType.VIEW, null, null, null, null, null, null, null);

            // then
            assertThat(result)
                    .extracting("id")
                    .containsExactly(postWithMoreDailyStats.getId(), postWithFewerDailyStats.getId());
        }

        @Test
        @DisplayName("조회순 기간 랭킹은 기간 내 일별 조회 집계 합계로 정렬한다")
        void findPostsWithConditions_viewPeriodRanking_usesRecentDailyStatsSum() {
            // given
            Post oldPostWithMoreViews =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 1L, 0L, 0L), 500L);
            createDailyStats(oldPostWithMoreViews, 0L, 7L, 0L, 0L);

            Post oldPostWithFewerViews =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 100L, 0L, 0L), 400L);
            createDailyStats(oldPostWithFewerViews, 1L, 3L, 0L, 0L);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.WEEK, PostSortType.VIEW, null, null, null, null, null, null, null);

            // then
            assertThat(result)
                    .extracting("id")
                    .containsExactly(oldPostWithMoreViews.getId(), oldPostWithFewerViews.getId());
        }

        @Test
        @DisplayName("추천순 기간 랭킹은 기간 내 일별 추천 집계 합계로 정렬한다")
        void findPostsWithConditions_likePeriodRanking_usesRecentDailyStatsSum() {
            // given
            Post oldPostWithMoreLikes =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 0L, 1L, 0L), 500L);
            createDailyStats(oldPostWithMoreLikes, 0L, 0L, 4L, 0L);

            Post oldPostWithFewerLikes =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 0L, 100L, 0L), 400L);
            createDailyStats(oldPostWithFewerLikes, 1L, 0L, 2L, 0L);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.WEEK, PostSortType.LIKE, null, null, null, null, null, null, null);

            // then
            assertThat(result)
                    .extracting("id")
                    .containsExactly(oldPostWithMoreLikes.getId(), oldPostWithFewerLikes.getId());
        }

        @Test
        @DisplayName("기간 랭킹 커서는 전체 누적값이 아니라 기간 내 일별 집계 합계로 다음 페이지를 조회한다")
        void findPostsWithConditions_periodRankingCursor_usesRecentDailyStatsSortValue() {
            // given
            Post firstPageLastPost =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 0L, 0L, 1_000L), 500L);
            createDailyStats(firstPageLastPost, 0L, 0L, 0L, 10L);

            Post secondPageFirstPost =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 0L, 0L, 999L), 400L);
            createDailyStats(secondPageFirstPost, 0L, 0L, 0L, 5L);

            Post secondPageSecondPost =
                    movePostCreatedAt(createPost(userA, PostStatusEnum.PUBLISHED, null, 0L, 0L, 998L), 300L);
            createDailyStats(secondPageSecondPost, 0L, 0L, 0L, 1L);

            PostCursor cursor = PostCursor.builder()
                    .sortValue(10L)
                    .createdAt(firstPageLastPost.getCreatedAt())
                    .id(Objects.requireNonNull(firstPageLastPost.getId()))
                    .sortType(PostSortType.COMMENT)
                    .build();

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    cursor, 10, PostPeriod.MONTH, PostSortType.COMMENT, null, null, null, null, null, null, null);

            // then
            assertThat(result)
                    .extracting("id")
                    .containsExactly(secondPageFirstPost.getId(), secondPageSecondPost.getId());
        }

        @Test
        @DisplayName("최신순 기간 필터는 기존처럼 게시물 작성일 기준으로 동작한다")
        void findPostsWithConditions_latestPeriod_keepsPostCreatedAtFilter() {
            // given
            Post recentPost = createPost(userA);
            Post oldPost = movePostCreatedAt(createPost(userA), 500L);
            createDailyStats(oldPost, 0L, 0L, 0L, 5L);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.MONTH, PostSortType.LATEST, null, null, null, null, null, null, null);

            // then
            assertThat(result).extracting("id").contains(recentPost.getId());
            assertThat(result).extracting("id").doesNotContain(oldPost.getId());
        }
    }

    @Nested
    @DisplayName("시간 정렬")
    class TemporalSortTest {
        private Post olderCreatedRecentlyUpdatedPost;
        private Post newerCreatedPost;

        // 작성일 순서와 수정일 순서가 서로 반대가 되도록, 먼저 작성된 글을 마지막에 다시 저장한다.
        @BeforeEach
        void setUpPostsWithDivergingTimestamps() {
            olderCreatedRecentlyUpdatedPost = movePostCreatedAt(createPost(userA), 2L);
            newerCreatedPost = movePostCreatedAt(createPost(userA), 1L);
            olderCreatedRecentlyUpdatedPost = postRepository.saveAndFlush(olderCreatedRecentlyUpdatedPost);
        }

        @Test
        @DisplayName("최신순은 수정일이 아니라 작성일 내림차순으로 정렬한다")
        void findPostsWithConditions_latest_ordersByCreatedAtDesc() {
            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);

            // then
            assertThat(result)
                    .extracting("id")
                    .containsExactly(newerCreatedPost.getId(), olderCreatedRecentlyUpdatedPost.getId());
        }

        @Test
        @DisplayName("최근 수정순은 수정일 내림차순으로 정렬한다")
        void findPostsWithConditions_updated_ordersByUpdatedAtDesc() {
            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.ALL, PostSortType.UPDATED, null, null, null, null, null, null, null);

            // then
            assertThat(result)
                    .extracting("id")
                    .containsExactly(olderCreatedRecentlyUpdatedPost.getId(), newerCreatedPost.getId());
        }

        @Test
        @DisplayName("최신순 커서는 작성일을 기준으로 다음 페이지를 조회한다")
        void findPostsWithConditions_latestCursor_continuesByCreatedAt() {
            // given
            List<PostWithSortValue> firstPage = postRepository.findPostsWithConditions(
                    null, 1, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);
            PostCursor cursor = PostCursor.from(
                    singleElement(firstPage).getPost(),
                    PostSortType.LATEST,
                    singleElement(firstPage).getSortValue());

            // when
            List<PostWithSortValue> secondPage = postRepository.findPostsWithConditions(
                    cursor, 1, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);

            // then
            assertThat(secondPage).extracting("id").containsExactly(olderCreatedRecentlyUpdatedPost.getId());
        }

        @Test
        @DisplayName("최근 수정순 커서는 수정일을 기준으로 다음 페이지를 조회한다")
        void findPostsWithConditions_updatedCursor_continuesByUpdatedAt() {
            // given
            List<PostWithSortValue> firstPage = postRepository.findPostsWithConditions(
                    null, 1, PostPeriod.ALL, PostSortType.UPDATED, null, null, null, null, null, null, null);
            PostCursor cursor = PostCursor.from(
                    singleElement(firstPage).getPost(),
                    PostSortType.UPDATED,
                    singleElement(firstPage).getSortValue());

            // when
            List<PostWithSortValue> secondPage = postRepository.findPostsWithConditions(
                    cursor, 1, PostPeriod.ALL, PostSortType.UPDATED, null, null, null, null, null, null, null);

            // then
            assertThat(secondPage).extracting("id").containsExactly(newerCreatedPost.getId());
        }

        @Test
        @DisplayName("최근 수정순 기간 필터도 수정일이 아니라 작성일 기준으로 동작한다")
        void findPostsWithConditions_updatedPeriod_keepsPostCreatedAtFilter() {
            // given
            Post longAgoCreatedPost = movePostCreatedAt(createPost(userA), 500L);
            postRepository.saveAndFlush(longAgoCreatedPost);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.MONTH, PostSortType.UPDATED, null, null, null, null, null, null, null);

            // then
            assertThat(result).extracting("id").doesNotContain(longAgoCreatedPost.getId());
            assertThat(result)
                    .extracting("id")
                    .contains(olderCreatedRecentlyUpdatedPost.getId(), newerCreatedPost.getId());
        }
    }

    @Nested
    @DisplayName("visibleToUserId 필터링")
    class VisibleToUserIdFilter {
        @Test
        @DisplayName("visibleToUserId 지정 시 PUBLISHED + 해당 사용자의 PRIVATE 게시물을 반환한다")
        void findPostsWithConditions_withVisibleToUserId_returnsPublishedAndOwnPosts() {
            // given
            Post publishedByA = createPost(userA, PostStatusEnum.PUBLISHED);
            Post draftByA = createPost(userA, PostStatusEnum.DRAFT);
            Post privateByA = createPost(userA, PostStatusEnum.PRIVATE);
            Post publishedByB = createPost(userB, PostStatusEnum.PUBLISHED);
            createPost(userB, PostStatusEnum.DRAFT);
            createPost(userB, PostStatusEnum.PRIVATE);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null,
                    10,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    null,
                    null,
                    Objects.requireNonNull(userA.getId()),
                    null,
                    null,
                    null);

            // then
            Set<UUID> resultIds =
                    result.stream().map(PostWithSortValue::getId).collect(Collectors.toCollection(LinkedHashSet::new));
            assertThat(resultIds)
                    .containsExactlyInAnyOrder(publishedByA.getId(), privateByA.getId(), publishedByB.getId());
            assertThat(resultIds).doesNotContain(draftByA.getId());
        }

        @Test
        @DisplayName("visibleToUserId가 null이면 PUBLISHED만 반환한다")
        void findPostsWithConditions_withoutVisibleToUserId_returnsPublishedOnly() {
            // given
            Post publishedByA = createPost(userA, PostStatusEnum.PUBLISHED);
            createPost(userA, PostStatusEnum.DRAFT);
            createPost(userA, PostStatusEnum.PRIVATE);
            Post publishedByB = createPost(userB, PostStatusEnum.PUBLISHED);
            createPost(userB, PostStatusEnum.DRAFT);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null, 10, PostPeriod.ALL, PostSortType.LATEST, null, null, null, null, null, null, null);

            // then
            Set<UUID> resultIds =
                    result.stream().map(PostWithSortValue::getId).collect(Collectors.toCollection(LinkedHashSet::new));
            assertThat(resultIds).containsExactlyInAnyOrder(publishedByA.getId(), publishedByB.getId());
        }

        @Test
        @DisplayName("visibleToUserId는 statuses보다 우선 적용된다")
        void findPostsWithConditions_visibleToUserIdOverridesStatuses() {
            // given
            Post publishedByA = createPost(userA, PostStatusEnum.PUBLISHED);
            Post draftByA = createPost(userA, PostStatusEnum.DRAFT);
            Post privateByA = createPost(userA, PostStatusEnum.PRIVATE);
            Post publishedByB = createPost(userB, PostStatusEnum.PUBLISHED);
            createPost(userB, PostStatusEnum.DRAFT);

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null,
                    10,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    List.of(PostStatusEnum.PUBLISHED),
                    null,
                    Objects.requireNonNull(userA.getId()),
                    null,
                    null,
                    null);

            // then
            Set<UUID> resultIds =
                    result.stream().map(PostWithSortValue::getId).collect(Collectors.toCollection(LinkedHashSet::new));
            assertThat(resultIds)
                    .containsExactlyInAnyOrder(publishedByA.getId(), privateByA.getId(), publishedByB.getId());
            assertThat(resultIds).doesNotContain(draftByA.getId());
        }

        @Test
        @DisplayName("viewerId 지정 시 차단한 작성자의 게시물은 제외한다")
        void findPostsWithConditions_withViewerId_excludesBannedAuthorPosts() {
            // given
            Post visiblePost = createPost(userA, PostStatusEnum.PUBLISHED);
            createPost(userB, PostStatusEnum.PUBLISHED);
            userBanRepository.save(
                    UserBan.builder().user(userA).bannedUser(userB).build());

            // when
            List<PostWithSortValue> result = postRepository.findPostsWithConditions(
                    null,
                    10,
                    PostPeriod.ALL,
                    PostSortType.LATEST,
                    null,
                    null,
                    null,
                    Objects.requireNonNull(userA.getId()),
                    null,
                    Objects.requireNonNull(userA.getId()),
                    null);

            // then
            assertThat(result).extracting("id").containsExactly(visiblePost.getId());
        }
    }
}
