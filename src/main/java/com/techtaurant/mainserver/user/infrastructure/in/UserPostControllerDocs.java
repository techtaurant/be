package com.techtaurant.mainserver.user.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponses;
import com.techtaurant.mainserver.post.dto.PostDetailResponse;
import com.techtaurant.mainserver.post.dto.PostListItemResponse;
import com.techtaurant.mainserver.post.entity.PostPeriod;
import com.techtaurant.mainserver.post.entity.PostSortType;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;

@Tag(name = "사용자", description = "사용자 API")
public interface UserPostControllerDocs {
    @Operation(
            summary = "내 게시물 목록 조회",
            description = "현재 로그인 사용자가 작성한 PUBLISHED/PRIVATE 게시물 목록을 커서 기반 페이지네이션으로 조회합니다. "
                    + "인증된 사용자만 호출할 수 있으며 DRAFT 게시물은 GET /api/posts/drafts API를 사용하세요.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {"AUTHENTICATION_REQUIRED"}),
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"BAD_REQUEST", "UNKNOWN_EXCEPTION"})
    })
    ApiResponse<CursorPageResponse<PostListItemResponse>> getMyPosts(
            @Parameter(hidden = true) UUID userId,
            @Parameter(description = "이전 응답의 nextCursor (첫 페이지는 생략)") String cursor,
            @Parameter(description = "페이지 크기 (1-100, 기본값 20)") @Min(1) @Max(100) int size,
            @Parameter(description = "기간 필터 (WEEK: 7일, MONTH: 30일, YEAR: 365일, ALL: 전체)") PostPeriod period,
            @Parameter(description = "정렬 기준 (LATEST: 작성일 최신순, UPDATED: 최근 수정순, VIEW: 조회순, LIKE: 추천순, COMMENT: 댓글순)")
                    PostSortType sort,
            @Parameter(description = "카테고리 ID 필터 (생략 시 전체)") UUID categoryId);

    @Operation(
            summary = "내 게시물 상세 조회",
            description = "현재 로그인 사용자가 작성한 게시물 상세 정보를 조회합니다. "
                    + "작성자 본인만 PUBLISHED/PRIVATE/DRAFT 게시물을 조회할 수 있으며, 조회 로그는 기록하지 않습니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "조회 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {"AUTHENTICATION_REQUIRED"}),
        @ApiErrorCodeResponse(
                statusType = PostStatus.class,
                values = {"POST_NOT_FOUND"}),
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"})
    })
    ApiResponse<PostDetailResponse> getMyPostDetail(
            @Parameter(hidden = true) UUID userId, @Parameter(description = "게시물 ID") UUID postId);
}
