package com.techtaurant.mainserver.post.dto;

import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostSortType;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 게시물 목록 커서
 *
 * 정렬 기준에 따라 다른 커서 값을 사용
 * - LATEST: createdAt, id
 * - UPDATED: updatedAt, id
 * - VIEW/LIKE/COMMENT: sortValue(해당 count), createdAt, id
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PostCursor {
    /** 정렬 기준 값 (LATEST/UPDATED는 기준 시각의 epoch milliseconds, 그 외는 조회수/좋아요수/댓글수) */
    long sortValue;

    /** UPDATED 정렬 시 updatedAt, 그 외 정렬 시 createdAt을 담는 보조 정렬 시간 필드 */
    @NonNull
    Instant createdAt;

    /** 게시물 ID */
    @NonNull
    UUID id;

    /** 정렬 타입 */
    @NonNull
    PostSortType sortType;

    /**
     * 커서를 Base64 인코딩된 문자열로 변환
     */
    public String encode() {
        String raw = sortType.name() + "|" + sortValue + "|" + createdAt + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Base64 인코딩된 커서 문자열을 PostCursor로 디코딩
     *
     * @param cursor Base64 인코딩된 커서 문자열
     * @return 디코딩된 PostCursor, 실패 시 null
     */
    public static PostCursor decode(String cursor) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            PostCursor pipeDelimitedCursor = decodePipeDelimited(decoded);
            if (pipeDelimitedCursor != null) {
                return pipeDelimitedCursor;
            }
            return decodeLegacyColonDelimited(decoded);
        } catch (Exception e) {
            return null;
        }
    }

    private static PostCursor decodePipeDelimited(String decoded) {
        String[] parts = decoded.split(Pattern.quote("|"), -1);
        if (parts.length != 4) {
            return null;
        }

        PostSortType sortType = PostSortType.fromString(parts[0]);
        Long sortValue = toLongOrNull(parts[1]);
        if (sortValue == null) {
            return null;
        }
        Instant timestamp = Instant.parse(parts[2]);
        UUID uuid = UUID.fromString(parts[3]);

        return PostCursor.builder()
                .sortValue(sortValue)
                .createdAt(timestamp)
                .id(uuid)
                .sortType(sortType)
                .build();
    }

    private static PostCursor decodeLegacyColonDelimited(String decoded) {
        String[] parts = decoded.split(":", -1);
        if (parts.length != 4) {
            return null;
        }

        PostSortType sortType = PostSortType.fromString(parts[0]);
        Long sortValue = toLongOrNull(parts[1]);
        if (sortValue == null) {
            return null;
        }
        Long timestamp = toLongOrNull(parts[2]);
        if (timestamp == null) {
            return null;
        }
        UUID uuid = UUID.fromString(parts[3]);

        return PostCursor.builder()
                .sortValue(sortValue)
                .createdAt(Instant.ofEpochMilli(timestamp))
                .id(uuid)
                .sortType(sortType)
                .build();
    }

    private static Long toLongOrNull(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 쿼리에서 실제 정렬에 사용한 값으로 커서를 생성합니다.
     *
     * @param post 게시물 엔티티
     * @param sortType 정렬 타입
     * @param sortValue 정렬에 사용된 값
     */
    public static PostCursor from(Post post, PostSortType sortType, long sortValue) {
        Instant cursorDate = sortType == PostSortType.UPDATED ? post.getUpdatedAt() : post.getCreatedAt();
        return PostCursor.builder()
                .sortValue(sortValue)
                .createdAt(cursorDate)
                .id(Objects.requireNonNull(post.getId()))
                .sortType(sortType)
                .build();
    }
}
