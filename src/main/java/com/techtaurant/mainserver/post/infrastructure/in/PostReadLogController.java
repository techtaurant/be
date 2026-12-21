package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.post.application.PostReadLogService;
import com.techtaurant.mainserver.post.dto.RecordPostReadRequest;
import com.techtaurant.mainserver.post.enums.PostStatus;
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
@RequestMapping("/api/posts")
@Validated
@RequiredArgsConstructor
public class PostReadLogController implements PostReadLogControllerDocs {
    private final PostReadLogService postReadLogService;

    @ApiErrorResponses(
            posts = {PostStatus.POST_NOT_FOUND},
            users = {UserStatus.USER_NOT_FOUND},
            includeAuthenticationErrors = true,
            includeValidationError = true)
    @PostMapping("/{postId}/read-logs")
    @Override
    public ApiResponse<Unit> toggleReadStatus(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID postId,
            @Valid @RequestBody RecordPostReadRequest request) {
        postReadLogService.toggleReadStatus(postId, userId, request.getIsRead());

        return ApiResponse.ok(Unit.INSTANCE);
    }
}
