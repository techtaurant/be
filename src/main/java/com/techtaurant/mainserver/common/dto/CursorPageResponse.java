package com.techtaurant.mainserver.common.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 커서 기반 페이지네이션 응답
 *
 * @param <T> 컨텐츠 타입
 */
@Schema(description = "커서 기반 페이지네이션 응답")
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CursorPageResponse<T> {
    /** 페이지 데이터 */
    @Schema(description = "페이지 데이터 목록", requiredMode = Schema.RequiredMode.REQUIRED)
    @NonNull
    List<T> content;

    /** 다음 페이지 커서 (마지막 페이지면 null) */
    @Schema(description = "다음 페이지 커서 (마지막 페이지면 null)", nullable = true)
    String nextCursor;

    /** 다음 페이지 존재 여부 */
    @Schema(description = "다음 페이지 존재 여부", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean hasNext;

    /** 현재 페이지 데이터 개수 */
    @Schema(description = "현재 페이지 데이터 개수", requiredMode = Schema.RequiredMode.REQUIRED)
    int size;
}
