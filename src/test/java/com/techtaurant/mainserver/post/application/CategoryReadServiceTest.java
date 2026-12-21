package com.techtaurant.mainserver.post.application;

import static com.techtaurant.mainserver.base.StrictMocks.strictMock;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import com.techtaurant.mainserver.post.dto.CategoryResponse;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryWithPostCountProjection;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class CategoryReadServiceTest {
    private final CategoryRepository categoryRepository = strictMock(CategoryRepository.class);

    private final CategoryReadService categoryReadService = new CategoryReadService(categoryRepository);

    private final User user = User.builder()
            .name("테스터")
            .email("tester@example.com")
            .provider(OAuthProvider.GOOGLE)
            .identifier("tester-" + UUID.randomUUID())
            .role(UserRole.USER)
            .profileImageUrl("https://example.com/profile.png")
            .build();

    {
        user.setId(UUID.randomUUID());
    }

    private CategoryWithPostCountProjection createProjection(
            UUID id, String name, String path, int depth, UUID parentId, long postCount) {
        return new CategoryWithPostCountProjection() {
            @Override
            public UUID getId() {
                return id;
            }

            @Override
            public String getName() {
                return name;
            }

            @Override
            public String getPath() {
                return path;
            }

            @Override
            public int getDepth() {
                return depth;
            }

            @Override
            public UUID getParentId() {
                return parentId;
            }

            @Override
            public long getPostCount() {
                return postCount;
            }
        };
    }

    @Nested
    @DisplayName("searchByPath")
    class SearchByPath {
        @Test
        @DisplayName("카테고리별 누적 게시물 개수를 함께 반환한다")
        void searchByPath_returnsCategoriesWithPostCounts() {
            // given
            UUID rootId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            doReturn(List.of(
                            createProjection(rootId, "java", "java", 1, null, 7L),
                            createProjection(childId, "spring", "java/spring", 2, rootId, 5L)))
                    .when(categoryRepository)
                    .findByUserIdAndPathPrefixWithPostCount(Objects.requireNonNull(user.getId()), "java");

            // when
            List<CategoryResponse> result =
                    categoryReadService.searchByPath(Objects.requireNonNull(user.getId()), "java");

            // then
            assertThat(result).hasSize(2);
            assertThat(result.get(0).getId()).isEqualTo(rootId);
            assertThat(result.get(0).getPostCount()).isEqualTo(7L);
            assertThat(result.get(1).getId()).isEqualTo(childId);
            assertThat(result.get(1).getParentId()).isEqualTo(rootId);
            assertThat(result.get(1).getPostCount()).isEqualTo(5L);
        }

        @Test
        @DisplayName("게시물이 없는 카테고리는 게시물 개수를 0으로 반환한다")
        void searchByPath_returnsZeroWhenCategoryHasNoPosts() {
            // given
            UUID categoryId = UUID.randomUUID();
            doReturn(List.of(createProjection(categoryId, "kotlin", "kotlin", 1, null, 0L)))
                    .when(categoryRepository)
                    .findByUserIdWithPostCount(Objects.requireNonNull(user.getId()));

            // when
            List<CategoryResponse> result =
                    categoryReadService.searchByPath(Objects.requireNonNull(user.getId()), null);

            // then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getPostCount()).isZero();
        }

        @Test
        @DisplayName("카테고리가 없으면 빈 목록을 반환한다")
        void searchByPath_returnsEmptyWhenNoCategories() {
            // given
            doReturn(Collections.emptyList())
                    .when(categoryRepository)
                    .findByUserIdWithPostCount(Objects.requireNonNull(user.getId()));

            // when
            List<CategoryResponse> result =
                    categoryReadService.searchByPath(Objects.requireNonNull(user.getId()), null);

            // then
            assertThat(result).isEmpty();
        }
    }
}
