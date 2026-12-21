package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.post.dto.TagResponse;
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository;
import com.techtaurant.mainserver.post.infrastructure.out.TagWithPostCountProjection;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class TagReadService {
    private static final String CURSOR_DELIMITER = "_";

    private final TagRepository tagRepository;

    public CursorPageResponse<TagResponse> getTagsWithPostCount(String name, String cursor, int size) {
        int limit = size + 1;

        List<TagWithPostCountProjection> searchedTags;
        if (cursor == null) {
            searchedTags = tagRepository.findAllWithPostCount(name, limit);
        } else {
            TagCursor tagCursor = parseCursor(cursor);
            searchedTags = tagRepository.findAllWithPostCountAfterCursor(
                    name, tagCursor.getLastPostCount(), tagCursor.getLastTagId(), limit);
        }

        boolean hasNext = searchedTags.size() > size;
        List<TagResponse> searchedTagResponses = searchedTags.stream()
                .limit(size)
                .map(projection -> toResponse(projection))
                .toList();

        String nextCursor;
        if (hasNext && !searchedTagResponses.isEmpty()) {
            TagResponse lastItem = searchedTagResponses.get(searchedTagResponses.size() - 1);
            nextCursor = lastItem.getPostCount() + CURSOR_DELIMITER + lastItem.getId();
        } else {
            nextCursor = null;
        }

        return CursorPageResponse.<TagResponse>builder()
                .content(searchedTagResponses)
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .size(searchedTagResponses.size())
                .build();
    }

    @Value
    @Builder
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class TagCursor {
        long lastPostCount;

        @NonNull
        UUID lastTagId;
    }

    /**
     * 커서 파싱: "{postCount}_{tagId}" → (lastPostCount, lastTagId)
     *
     * 커서는 마지막으로 조회한 태그의 정보를 담고 있으며,
     * 다음 페이지 조회 시 이 값보다 뒤에 있는 항목들을 가져옴
     */
    private TagCursor parseCursor(String cursor) {
        String[] parts = cursor.split(CURSOR_DELIMITER, 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid cursor format");
        }
        return TagCursor.builder()
                .lastPostCount(Long.parseLong(parts[0]))
                .lastTagId(UUID.fromString(parts[1]))
                .build();
    }

    private TagResponse toResponse(TagWithPostCountProjection projection) {
        return TagResponse.builder()
                .id(projection.getId())
                .name(projection.getName())
                .postCount(projection.getPostCount())
                .build();
    }
}
