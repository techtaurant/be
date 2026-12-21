package com.techtaurant.mainserver.link.dto;

import com.techtaurant.mainserver.link.entity.Link;
import com.techtaurant.mainserver.link.enums.LinkSortType;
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
 * 공개 링크 목록 커서
 *
 * 정렬 타입을 커서에 명시적으로 담아, 커서가 어떤 정렬에 속하는지 한눈에 알 수 있도록 합니다.
 * 정렬 타입별로 사용하는 키셋 값이 다릅니다.
 * - PUBLISHED: sortInstant = 링크 생성일(createdAt), id (sortValue 미사용)
 * - LIKE/SAVE: sortValue = 기간 내 일별 집계 합, sortInstant = createdAt, id
 *
 * 인코딩 형식: Base64Url("{sortType}|{sortValue}|{sortInstant}|{id}")
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LinkCursor {
    private static final String CURSOR_DELIMITER = "|";

    /** 정렬 타입 */
    @NonNull
    LinkSortType sortType;

    /** LIKE/SAVE의 기간 집계 합 (PUBLISHED는 미사용, 0) */
    long sortValue;

    /** 링크 생성일 */
    @NonNull
    Instant sortInstant;

    /** 링크 ID */
    @NonNull
    UUID id;

    public String encode() {
        String raw =
                sortType.name() + CURSOR_DELIMITER + sortValue + CURSOR_DELIMITER + sortInstant + CURSOR_DELIMITER + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static LinkCursor decode(String cursor) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = decoded.split(Pattern.quote(CURSOR_DELIMITER), -1);
            if (parts.length != 4) {
                throw new IllegalArgumentException("Failed requirement.");
            }
            return LinkCursor.builder()
                    .sortType(LinkSortType.fromString(parts[0]))
                    .sortValue(Long.parseLong(parts[1]))
                    .sortInstant(parseInstant(parts[2]))
                    .id(UUID.fromString(parts[3]))
                    .build();
        } catch (Throwable exception) {
            return null;
        }
    }

    private static Instant parseInstant(String value) {
        Long epochMillis;
        try {
            epochMillis = Long.parseLong(value);
        } catch (NumberFormatException exception) {
            epochMillis = null;
        }
        if (epochMillis != null) {
            return Instant.ofEpochMilli(epochMillis);
        }
        return Instant.parse(value);
    }

    /**
     * 쿼리에서 실제 정렬에 사용한 값으로 다음 페이지 커서를 생성합니다.
     *
     * @param link 마지막 링크 엔티티
     * @param sortType 정렬 타입
     * @param sortValue LIKE/SAVE 정렬에 사용된 기간 집계 합 (PUBLISHED는 무시됨)
     */
    public static LinkCursor from(Link link, LinkSortType sortType, long sortValue) {
        return LinkCursor.builder()
                .sortType(sortType)
                .sortValue(sortValue)
                .sortInstant(link.getCreatedAt())
                .id(Objects.requireNonNull(link.getId()))
                .build();
    }
}
