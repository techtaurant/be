package com.techtaurant.mainserver.comment.infrastructure.in;

import com.techtaurant.mainserver.comment.dto.CommentResponse;
import com.techtaurant.mainserver.comment.dto.CreateCommentRequest;
import com.techtaurant.mainserver.comment.dto.UpdateCommentRequest;
import com.techtaurant.mainserver.comment.enums.CommentStatus;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponses;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import com.techtaurant.mainserver.user.enums.UserStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;

@Tag(name = "댓글", description = "댓글 API")
public interface CommentControllerDocs {
    @Operation(summary = "댓글 작성", description = "새 댓글 또는 대댓글을 작성합니다")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "작성 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = CommentStatus.class,
                values = {"COMMENT_PARENT_MISMATCH", "COMMENT_MAX_DEPTH_EXCEEDED"}),
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {"AUTHENTICATION_REQUIRED"}),
        @ApiErrorCodeResponse(
                statusType = PostStatus.class,
                values = {"POST_NOT_FOUND"}),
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
    ApiResponse<CommentResponse> createComment(UUID userId, CreateCommentRequest request);

    @Operation(summary = "댓글 수정", description = "댓글 내용을 수정합니다. 본인 댓글만 수정 가능합니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "수정 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = CommentStatus.class,
                values = {"COMMENT_NOT_FOUND", "COMMENT_ALREADY_DELETED", "COMMENT_AUTHOR_MISMATCH"}),
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {"AUTHENTICATION_REQUIRED"}),
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"}),
    })
    ApiResponse<CommentResponse> updateComment(UUID userId, UUID commentId, @Valid UpdateCommentRequest request);

    @Operation(summary = "댓글 삭제", description = "댓글을 삭제합니다. 본인 댓글만 삭제 가능하며, 내용은 블라인드 처리됩니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "삭제 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = CommentStatus.class,
                values = {"COMMENT_NOT_FOUND", "COMMENT_ALREADY_DELETED", "COMMENT_AUTHOR_MISMATCH"}),
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {"AUTHENTICATION_REQUIRED"}),
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"}),
    })
    void deleteComment(UUID userId, UUID commentId);
}
