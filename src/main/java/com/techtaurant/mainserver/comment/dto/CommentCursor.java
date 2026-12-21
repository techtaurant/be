package com.techtaurant.mainserver.comment.dto;

import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.enums.CommentSortType;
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
 * 댓글 목록 커서
 *
 * 정렬 기준에 따라 다른 커서 값을 사용
 * - LATEST: createdAt, id
 * - LIKE/REPLY: sortValue(해당 count), createdAt, id
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CommentCursor {
    /** 정렬 기준 값 (좋아요수, 대댓글수) */
    long sortValue;

    /** 댓글 생성 시간 */
    @NonNull
    Instant createdAt;

    /** 댓글 ID */
    @NonNull
    UUID id;

    /** 정렬 타입 */
    @NonNull
    CommentSortType sortType;

    /**
     * 커서를 Base64 인코딩된 문자열로 변환
     */
    public String encode() {
        String raw = sortType.name() + "|" + sortValue + "|" + createdAt + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Base64 인코딩된 커서 문자열을 CommentCursor로 디코딩
     *
     * @param cursor Base64 인코딩된 커서 문자열
     * @return 디코딩된 CommentCursor, 실패 시 null
     */
    public static CommentCursor decode(String cursor) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            CommentCursor pipeDelimitedCursor = decodePipeDelimited(decoded);
            if (pipeDelimitedCursor != null) {
                return pipeDelimitedCursor;
            }
            return decodeLegacyColonDelimited(decoded);
        } catch (Exception e) {
            return null;
        }
    }

    private static CommentCursor decodePipeDelimited(String decoded) {
        String[] parts = decoded.split(Pattern.quote("|"), -1);
        if (parts.length != 4) {
            return null;
        }

        CommentSortType sortType = CommentSortType.fromString(parts[0]);
        Long sortValue = parseLongOrNull(parts[1]);
        if (sortValue == null) {
            return null;
        }
        Instant timestamp = Instant.parse(parts[2]);
        UUID uuid = UUID.fromString(parts[3]);

        return CommentCursor.builder()
                .sortValue(sortValue)
                .createdAt(timestamp)
                .id(uuid)
                .sortType(sortType)
                .build();
    }

    private static CommentCursor decodeLegacyColonDelimited(String decoded) {
        String[] parts = decoded.split(":", -1);
        if (parts.length != 4) {
            return null;
        }

        CommentSortType sortType = CommentSortType.fromString(parts[0]);
        Long sortValue = parseLongOrNull(parts[1]);
        if (sortValue == null) {
            return null;
        }
        Long timestamp = parseLongOrNull(parts[2]);
        if (timestamp == null) {
            return null;
        }
        UUID uuid = UUID.fromString(parts[3]);

        return CommentCursor.builder()
                .sortValue(sortValue)
                .createdAt(Instant.ofEpochMilli(timestamp))
                .id(uuid)
                .sortType(sortType)
                .build();
    }

    /**
     * Comment 엔티티에서 커서 생성
     *
     * @param comment 댓글 엔티티
     * @param sortType 정렬 타입
     */
    public static CommentCursor from(Comment comment, CommentSortType sortType) {
        long sortValue =
                switch (sortType) {
                    case LATEST -> 0L;
                    case LIKE -> comment.getLikeCount();
                    case REPLY -> comment.getReplyCount();
                };
        return CommentCursor.builder()
                .sortValue(sortValue)
                .createdAt(comment.getCreatedAt())
                .id(Objects.requireNonNull(comment.getId()))
                .sortType(sortType)
                .build();
    }

    // 숫자가 아닌 값에서 예외를 던지면 decode가 legacy 형식을 시도하지 않고 끝나므로, 예외 대신 null을 돌려준다.
    private static Long parseLongOrNull(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
