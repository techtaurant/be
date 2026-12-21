package com.techtaurant.mainserver.link.infrastructure.out;

import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 정렬 순서대로 조회된 링크 ID와 실제 정렬값
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class RankedLinkId {
    /** 링크 ID */
    @NonNull
    UUID linkId;

    /** LIKE/SAVE 정렬 시 기간 집계 합 (PUBLISHED는 0) */
    long sortValue;
}
