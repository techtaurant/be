package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponses;
import com.techtaurant.mainserver.post.dto.RecordPostReadRequest;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import com.techtaurant.mainserver.user.enums.UserStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;

@Tag(name = "게시물", description = "게시물 API")
public interface PostReadLogControllerDocs {
    @Operation(
            summary = "게시물 읽음 상태 변경",
            description = "게시물에 대한 읽음 상태를 변경합니다. isRead=true: 읽음 표시, isRead=false: 안읽음 표시. 인증된 사용자만 호출 가능합니다.")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "읽음 상태 변경 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {"AUTHENTICATION_REQUIRED"}),
        @ApiErrorCodeResponse(
                statusType = PostStatus.class,
                values = {"POST_NOT_FOUND"}),
        @ApiErrorCodeResponse(
                statusType = UserStatus.class,
                values = {"USER_NOT_FOUND"}),
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"}),
    })
    ApiResponse<Unit> toggleReadStatus(UUID userId, UUID postId, @Valid RecordPostReadRequest request);
}
