package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponses;
import com.techtaurant.mainserver.post.dto.TagResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "태그", description = "태그 API")
public interface TagReadControllerDocs {
    @Operation(summary = "태그 목록 조회", description = "게시물 개수 기준 내림차순으로 정렬된 태그 목록을 조회합니다. 검색어(name)가 있으면 부분 일치 검색을 수행합니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"}),
    })
    ApiResponse<CursorPageResponse<TagResponse>> getTags(
            @Parameter(description = "검색할 태그 이름 (부분 일치)") String name,
            @Parameter(description = "다음 페이지 커서 (첫 페이지는 null)") String cursor,
            @Parameter(description = "페이지 크기 (기본값: 20)") int size);
}
