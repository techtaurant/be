package com.techtaurant.mainserver.post.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.Categories.CATEGORIES;
import static com.techtaurant.mainserver.jooq.tables.Posts.POSTS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.Categories;
import com.techtaurant.mainserver.jooq.tables.records.CategoriesRecord;
import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.SortField;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CategoryRepositoryCustomImpl implements CategoryRepository {
    private final DSLContext dsl;

    private final Categories descendant = CATEGORIES.as("descendant");

    @Override
    public Category save(Category category) {
        UUID id = category.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            category.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(CATEGORIES)
                .set(CATEGORIES.ID, id)
                .set(CATEGORIES.USER_ID, requireNotNull(category.getUser().getId()))
                .set(CATEGORIES.NAME, category.getName())
                .set(CATEGORIES.PATH, category.getPath())
                .set(CATEGORIES.DEPTH, category.getDepth())
                .set(
                        CATEGORIES.PARENT_ID,
                        category.getParent() == null
                                ? null
                                : category.getParent().getId())
                .set(CATEGORIES.CREATED_AT_UTC, category.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(CATEGORIES.UPDATED_AT_UTC, now)
                .onConflict(CATEGORIES.ID)
                .doUpdate()
                .set(CATEGORIES.NAME, category.getName())
                .set(CATEGORIES.PATH, category.getPath())
                .set(CATEGORIES.DEPTH, category.getDepth())
                .set(
                        CATEGORIES.PARENT_ID,
                        category.getParent() == null
                                ? null
                                : category.getParent().getId())
                .set(CATEGORIES.UPDATED_AT_UTC, now)
                .execute();
        category.setUpdatedAt(now.toInstant());
        return category;
    }

    @Override
    public void deleteAllInBatch() {
        dsl.deleteFrom(CATEGORIES).execute();
    }

    @Override
    public Category findByUserAndPath(User user, String path) {
        List<Category> categories =
                fetchCategories(CATEGORIES.USER_ID.eq(user.getId()).and(CATEGORIES.PATH.eq(path)), user);
        return categories.isEmpty() ? null : categories.get(0);
    }

    @Override
    public List<Category> findByUserId(UUID userId) {
        return fetchCategories(
                CATEGORIES.USER_ID.eq(userId), userReference(userId), CATEGORIES.DEPTH.asc(), CATEGORIES.NAME.asc());
    }

    @Override
    public List<Category> findByUserIdAndPathPrefix(UUID userId, String pathPrefix) {
        return fetchCategories(
                CATEGORIES.USER_ID.eq(userId).and(CATEGORIES.PATH.like(pathPrefix + "%")),
                userReference(userId),
                CATEGORIES.DEPTH.asc(),
                CATEGORIES.NAME.asc());
    }

    @Override
    public List<CategoryWithPostCountProjection> findByUserIdWithPostCount(UUID userId) {
        return fetchCategoryCounts(CATEGORIES.USER_ID.eq(userId));
    }

    @Override
    public List<CategoryWithPostCountProjection> findByUserIdAndPathPrefixWithPostCount(
            UUID userId, String pathPrefix) {
        return fetchCategoryCounts(CATEGORIES.USER_ID.eq(userId).and(CATEGORIES.PATH.like(pathPrefix + "%")));
    }

    private List<Category> fetchCategories(Condition condition, User owner, SortField<?>... orderBy) {
        return dsl.selectFrom(CATEGORIES)
                .where(condition)
                .orderBy(Arrays.asList(orderBy))
                .fetch()
                .map(record -> toCategory(record, owner));
    }

    private List<CategoryWithPostCountProjection> fetchCategoryCounts(Condition condition) {
        Field<Long> postCount = DSL.coalesce(DSL.countDistinct(POSTS.ID).cast(Long.class), 0L);
        Condition descendantPath =
                descendant.PATH.eq(CATEGORIES.PATH).or(descendant.PATH.like(CATEGORIES.PATH.concat("/%")));

        return dsl.select(
                        CATEGORIES.ID,
                        CATEGORIES.NAME,
                        CATEGORIES.PATH,
                        CATEGORIES.DEPTH,
                        CATEGORIES.PARENT_ID,
                        postCount)
                .from(CATEGORIES)
                .leftJoin(descendant)
                .on(descendant.USER_ID.eq(CATEGORIES.USER_ID).and(descendantPath))
                .leftJoin(POSTS)
                .on(POSTS.CATEGORY_ID.eq(descendant.ID))
                .where(condition)
                .groupBy(CATEGORIES.ID, CATEGORIES.NAME, CATEGORIES.PATH, CATEGORIES.DEPTH, CATEGORIES.PARENT_ID)
                .orderBy(CATEGORIES.DEPTH.asc(), CATEGORIES.NAME.asc())
                .fetch(record -> CategoryPostCount.builder()
                        .id(requireNotNull(record.get(CATEGORIES.ID)))
                        .name(requireNotNull(record.get(CATEGORIES.NAME)))
                        .path(requireNotNull(record.get(CATEGORIES.PATH)))
                        .depth(requireNotNull(record.get(CATEGORIES.DEPTH)))
                        .parentId(record.get(CATEGORIES.PARENT_ID))
                        .postCount(requireNotNull(record.get(postCount)))
                        .build());
    }

    private Category toCategory(CategoriesRecord record, User owner) {
        Category category = Category.builder()
                .user(owner)
                .name(requireNotNull(record.getName()))
                .path(requireNotNull(record.getPath()))
                .depth(requireNotNull(record.getDepth()))
                .build();
        category.setId(requireNotNull(record.getId()));
        UUID parentId = record.getParentId();
        Category parent = null;
        if (parentId != null) {
            parent = Category.builder().user(owner).name("").path("").depth(1).build();
            parent.setId(parentId);
        }
        category.setParent(parent);
        category.setCreatedAt(requireNotNull(record.getCreatedAtUtc()).toInstant());
        category.setUpdatedAt(requireNotNull(record.getUpdatedAtUtc()).toInstant());
        return category;
    }

    private User userReference(UUID userId) {
        User user = User.builder()
                .name("")
                .email("")
                .provider(OAuthProvider.GOOGLE)
                .identifier("")
                .role(UserRole.USER)
                .profileImageUrl("")
                .build();
        user.setId(userId);
        return user;
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class CategoryPostCount implements CategoryWithPostCountProjection {
        @NonNull
        UUID id;

        @NonNull
        String name;

        @NonNull
        String path;

        int depth;

        UUID parentId;

        long postCount;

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
    }
}
