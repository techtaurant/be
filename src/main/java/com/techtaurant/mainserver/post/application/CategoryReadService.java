package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.post.dto.CategoryResponse;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository;
import com.techtaurant.mainserver.post.infrastructure.out.CategoryWithPostCountProjection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 카테고리 조회 서비스
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CategoryReadService {
    private final CategoryRepository categoryRepository;

    /**
     * 카테고리 path prefix 검색
     *
     * @param userId 검색 대상 유저 ID
     * @param pathPrefix 카테고리 경로 prefix (null이면 전체 조회)
     * @return 해당 prefix로 시작하는 카테고리 목록 (게시물 수 포함)
     */
    public List<CategoryResponse> searchByPath(UUID userId, String pathPrefix) {
        List<CategoryWithPostCountProjection> categories;
        if (pathPrefix == null || UnicodeWhitespace.isBlank(pathPrefix)) {
            categories = categoryRepository.findByUserIdWithPostCount(userId);
        } else {
            categories = categoryRepository.findByUserIdAndPathPrefixWithPostCount(userId, pathPrefix);
        }
        return categories.stream()
                .map(projection -> CategoryResponse.from(projection))
                .toList();
    }
}
