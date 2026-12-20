package com.techtaurant.mainserver.post.infrastructure.out;

import com.techtaurant.mainserver.post.entity.Tag;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface TagRepository extends Repository<Tag, UUID>, TagRepositoryCustom {
    @Override
    Tag findByName(String name);

    @Override
    List<Tag> findByNameIn(Collection<String> names);

    @Override
    List<TagWithPostCountProjection> findAllWithPostCount(String name, int limit);

    /**
     * 커서 기반 페이지네이션으로 태그 목록 조회
     *
     * 정렬: postCount DESC, id ASC (게시물 많은 순, 동점이면 id 순)
     * 커서: 마지막으로 조회한 태그의 (postCount, id) 조합
     *
     * 다음 페이지 조건:
     * - postCount가 커서보다 작거나
     * - postCount가 같으면 id가 커서보다 큰 항목
     */
    @Override
    List<TagWithPostCountProjection> findAllWithPostCountAfterCursor(
            String name, long lastPostCount, UUID lastTagId, int limit);
}
