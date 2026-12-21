package com.techtaurant.mainserver.sitemap.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.config.ShedLockConfig;
import com.techtaurant.mainserver.post.dto.PostForSitemap;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.sitemap.infrastructure.out.SitemapStorage;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class SitemapIntegrationTest extends IntegrationTest {
    @Autowired
    private PostRepository posts;

    @Autowired
    private UserRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("cursor pages contain only published posts without overlap and use persisted modification time")
    void cursor_pages_contain_only_published_posts_without_overlap_and_use_persisted_modification_time() {
        User user = users.save(User.builder()
                .name("sitemap")
                .email(UUID.randomUUID() + "@example.com")
                .provider(OAuthProvider.GOOGLE)
                .identifier(UUID.randomUUID().toString())
                .role(UserRole.USER)
                .profileImageUrl("https://example.com/image")
                .build());
        List<Post> published = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            published.add(posts.save(Post.builder()
                    .title("public-" + index)
                    .content("body")
                    .author(user)
                    .build()));
        }
        posts.save(Post.builder()
                .title("private")
                .content("body")
                .author(user)
                .status(PostStatusEnum.PRIVATE)
                .build());
        posts.save(Post.builder()
                .title("draft")
                .content("body")
                .author(user)
                .status(PostStatusEnum.DRAFT)
                .build());
        Post deleted = posts.save(
                Post.builder().title("deleted").content("body").author(user).build());
        jdbc.update("DELETE FROM posts WHERE id = ?", deleted.getId());
        Instant modifiedAt = Instant.parse("2025-01-02T03:04:05Z");
        for (Post publishedPost : published) {
            jdbc.update(
                    "UPDATE posts SET updated_at_utc = ?::timestamptz WHERE id = ?",
                    modifiedAt.toString(),
                    publishedPost.getId());
        }
        List<PostForSitemap> first = posts.findPostsForSitemap(null, 2);
        List<PostForSitemap> second =
                posts.findPostsForSitemap(first.get(first.size() - 1).getId(), 2);
        assertThat(first).hasSize(2);
        assertThat(second).hasSize(1);
        assertThat(Stream.concat(first.stream(), second.stream()).toList())
                .containsExactlyElementsOf(published.stream()
                        .sorted(Comparator.comparing(Post::getId))
                        .map(publishedPost -> PostForSitemap.builder()
                                .id(Objects.requireNonNull(publishedPost.getId()))
                                .updatedAt(modifiedAt)
                                .build())
                        .toList());
        assertThat(posts.findPostsForSitemap(second.get(second.size() - 1).getId(), 2))
                .isEmpty();
    }

    @Test
    @DisplayName("independent Spring contexts skip the same active lock and honor the minimum lease")
    void independent_Spring_contexts_skip_the_same_active_lock_and_honor_the_minimum_lease() {
        PostRepository repository = strictMock(PostRepository.class);
        SitemapStorage storage = mock(SitemapStorage.class);
        doReturn(List.of(PostForSitemap.builder()
                        .id(UUID.randomUUID())
                        .updatedAt(Instant.EPOCH)
                        .build()))
                .when(repository)
                .findPostsForSitemap(null, 50_000);
        runner(repository, storage).run(first -> {
            runner(repository, storage).run(second -> {
                SitemapScheduler firstScheduler = first.getBean(SitemapScheduler.class);
                SitemapScheduler secondScheduler = second.getBean(SitemapScheduler.class);
                assertThat(AopUtils.isAopProxy(firstScheduler)).isTrue();
                doAnswer(invocation -> {
                            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                                    .isFalse();
                            ExecutorService contender = Executors.newSingleThreadExecutor();
                            try {
                                contender
                                        .submit(() -> secondScheduler.generate())
                                        .get(5, TimeUnit.SECONDS);
                            } finally {
                                contender.shutdownNow();
                            }
                            return null;
                        })
                        .when(storage)
                        .publishXml(eq("sitemap/posts-1.xml"), any());
                firstScheduler.generate();
                secondScheduler.generate();
                verify(repository, times(1)).findPostsForSitemap(any(), anyInt());
                verify(storage, times(1)).publishXml(eq("sitemap/posts-1.xml"), any());

                jdbc.update("UPDATE shedlock SET lock_until = (now() AT TIME ZONE 'UTC') - interval '1 second'");
                secondScheduler.generate();
                verify(repository, times(2)).findPostsForSitemap(any(), anyInt());
            });
        });
    }

    @Test
    @DisplayName("failed annotation protected execution can run again after the minimum lease expires")
    void failed_annotation_protected_execution_can_run_again_after_the_minimum_lease_expires() {
        PostRepository repository = strictMock(PostRepository.class);
        SitemapStorage storage = mock(SitemapStorage.class);
        doThrow(new IllegalStateException("DB unavailable")).when(repository).findPostsForSitemap(null, 50_000);
        runner(repository, storage).run(context -> {
            SitemapScheduler scheduler = context.getBean(SitemapScheduler.class);
            assertThatThrownBy(() -> scheduler.generate()).isInstanceOf(IllegalStateException.class);
            doReturn(List.of(PostForSitemap.builder()
                            .id(UUID.randomUUID())
                            .updatedAt(Instant.EPOCH)
                            .build()))
                    .when(repository)
                    .findPostsForSitemap(null, 50_000);
            scheduler.generate();
            verify(storage, never()).publishXml(eq("sitemap/posts-1.xml"), any());
            jdbc.update("UPDATE shedlock SET lock_until = (now() AT TIME ZONE 'UTC') - interval '1 second'");
            scheduler.generate();
            verify(storage, times(1)).publishXml(eq("sitemap/posts-1.xml"), any());
        });
    }

    private ApplicationContextRunner runner(PostRepository repository, SitemapStorage storage) {
        return new ApplicationContextRunner()
                .withPropertyValues("app.client-base-url=https://techtaurant.com")
                .withUserConfiguration(
                        ShedLockConfig.class, SitemapScheduler.class, SitemapService.class, SitemapXmlWriter.class)
                .withBean(DataSource.class, () -> dataSource)
                .withBean(PostRepository.class, () -> repository)
                .withBean(SitemapStorage.class, () -> storage);
    }
}
