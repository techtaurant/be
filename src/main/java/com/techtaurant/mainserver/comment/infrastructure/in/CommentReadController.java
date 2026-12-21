package com.techtaurant.mainserver.comment.infrastructure.in;

import com.techtaurant.mainserver.comment.application.CommentReadService;
import com.techtaurant.mainserver.comment.dto.CommentListResponse;
import com.techtaurant.mainserver.comment.enums.CommentSortType;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 댓글 조회 API 컨트롤러 (비회원 접근 가능)
 */
@RestController
@RequestMapping("/open-api/comments")
@Validated
@RequiredArgsConstructor
public class CommentReadController implements CommentReadControllerDocs {
    private final CommentReadService commentReadService;

    @ApiErrorResponses(includeValidationError = true)
    @GetMapping("/posts/{postId}")
    @Override
    public ApiResponse<CursorPageResponse<CommentListResponse>> getParentComments(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID postId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "LATEST") CommentSortType sort) {
        return ApiResponse.ok(commentReadService.getParentComments(postId, cursor, size, sort, userId));
    }

    @ApiErrorResponses(includeValidationError = true)
    @GetMapping("/{commentId}/replies")
    @Override
    public ApiResponse<CursorPageResponse<CommentListResponse>> getReplies(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID commentId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "LATEST") CommentSortType sort) {
        return ApiResponse.ok(commentReadService.getReplies(commentId, cursor, size, sort, userId));
    }
}
