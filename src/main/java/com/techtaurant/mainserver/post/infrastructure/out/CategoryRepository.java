package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.user.entity.User;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface CategoryRepository extends Repository<Category, UUID>, CategoryRepositoryCustom {
    @Override
    Category save(Category category);

    @Override
    void deleteAllInBatch();

    @Override
    Category findByUserAndPath(User user, String path);

    /**
     * 유저의 전체 카테고리 조회
     */
    @Override
    List<Category> findByUserId(UUID userId);

    /**
     * 유저의 특정 path prefix로 시작하는 카테고리 조회
     * Native query + LIKE 'prefix%' 패턴으로 B-tree 인덱스(idx_category_user_path_prefix) 활용
     */
    @Override
    List<Category> findByUserIdAndPathPrefix(UUID userId, String pathPrefix);

    /**
     * 유저의 전체 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    @Override
    List<CategoryWithPostCountProjection> findByUserIdWithPostCount(UUID userId);

    /**
     * 유저의 특정 path prefix로 시작하는 카테고리를 게시물 수와 함께 조회
     * 각 카테고리 자신과 하위 카테고리에 속한 게시물 수를 함께 집계한다.
     */
    @Override
    List<CategoryWithPostCountProjection> findByUserIdAndPathPrefixWithPostCount(UUID userId, String pathPrefix);
}
