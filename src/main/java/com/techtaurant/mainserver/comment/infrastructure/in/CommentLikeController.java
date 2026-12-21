package com.techtaurant.mainserver.comment.infrastructure.in;

import com.techtaurant.mainserver.comment.application.CommentLikeLogService;
import com.techtaurant.mainserver.comment.dto.RecordCommentLikeRequest;
import com.techtaurant.mainserver.comment.enums.CommentStatus;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.user.enums.UserStatus;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/comments")
@Validated
@RequiredArgsConstructor
public class CommentLikeController implements CommentLikeControllerDocs {
    private final CommentLikeLogService commentLikeLogService;

    @ApiErrorResponses(
            comments = {CommentStatus.COMMENT_NOT_FOUND},
            users = {UserStatus.ID_NOT_FOUND},
            includeAuthenticationErrors = true,
            includeValidationError = true)
    @PostMapping("/{commentId}/like")
    @Override
    public ApiResponse<Unit> recordLike(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID commentId,
            @Valid @RequestBody RecordCommentLikeRequest request) {
        commentLikeLogService.recordLike(commentId, userId, request.getLikeStatus());

        return ApiResponse.ok(Unit.INSTANCE);
    }
}
