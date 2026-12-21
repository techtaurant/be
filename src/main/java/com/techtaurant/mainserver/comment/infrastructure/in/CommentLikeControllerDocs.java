package com.techtaurant.mainserver.comment.infrastructure.in;

import com.techtaurant.mainserver.comment.dto.RecordCommentLikeRequest;
import com.techtaurant.mainserver.comment.enums.CommentStatus;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponses;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import com.techtaurant.mainserver.user.enums.UserStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;

@Tag(name = "댓글", description = "댓글 API")
public interface CommentLikeControllerDocs {
    @Operation(summary = "댓글 좋아요 상태 변경", description = "댓글에 대한 좋아요 상태(NONE/LIKE/DISLIKE)를 기록합니다. 인증된 사용자만 호출 가능합니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "좋아요/취소 기록 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {"AUTHENTICATION_REQUIRED"}),
        @ApiErrorCodeResponse(
                statusType = CommentStatus.class,
                values = {"COMMENT_NOT_FOUND"}),
        @ApiErrorCodeResponse(
                statusType = UserStatus.class,
                values = {"ID_NOT_FOUND"}),
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"}),
    })
    ApiResponse<Unit> recordLike(UUID userId, UUID commentId, @Valid RecordCommentLikeRequest request);
}
