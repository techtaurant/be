package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.Category;
import com.techtaurant.mainserver.user.entity.User;
import java.util.List;
import java.util.UUID;

public interface CategoryRepositoryCustom {
    Category save(Category category);

    void deleteAllInBatch();

    Category findByUserAndPath(User user, String path);

    List<Category> findByUserId(UUID userId);

    List<Category> findByUserIdAndPathPrefix(UUID userId, String pathPrefix);

    List<CategoryWithPostCountProjection> findByUserIdWithPostCount(UUID userId);

    List<CategoryWithPostCountProjection> findByUserIdAndPathPrefixWithPostCount(UUID userId, String pathPrefix);
}
