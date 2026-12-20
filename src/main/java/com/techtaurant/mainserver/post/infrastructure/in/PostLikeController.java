package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.post.application.PostLikeLogService;
import com.techtaurant.mainserver.post.dto.RecordPostLikeRequest;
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
public class PostLikeController implements PostLikeControllerDocs {
    private final PostLikeLogService postLikeLogService;

    @ApiErrorResponses(
            posts = {PostStatus.POST_NOT_FOUND},
            users = {UserStatus.ID_NOT_FOUND},
            includeAuthenticationErrors = true,
            includeValidationError = true)
    @PostMapping("/{postId}/like")
    @Override
    public ApiResponse<Unit> recordLike(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID postId,
            @Valid @RequestBody RecordPostLikeRequest request) {
        postLikeLogService.recordLike(postId, userId, request.getLikeStatus());

        return ApiResponse.ok(Unit.INSTANCE);
    }
}
