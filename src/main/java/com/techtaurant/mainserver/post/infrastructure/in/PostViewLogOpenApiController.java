package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.common.util.HttpRequestUtils;
import com.techtaurant.mainserver.post.application.PostDetailReadService;
import com.techtaurant.mainserver.post.application.PostViewLogService;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.security.SecurityConstants;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.OPEN_API_PREFIX + "/posts")
@Validated
@RequiredArgsConstructor
public class PostViewLogOpenApiController implements PostViewLogOpenApiControllerDocs {
    private final PostDetailReadService postDetailReadService;
    private final PostViewLogService postViewLogService;

    @ApiErrorResponses(posts = {PostStatus.POST_NOT_FOUND})
    @PostMapping("/{postId}/view-logs")
    @Override
    public ApiResponse<Unit> recordPostView(
            @PathVariable UUID postId, HttpServletRequest request, @AuthenticationPrincipal UUID userId) {
        postDetailReadService.getAccessiblePostDetailById(postId, userId);
        postViewLogService.recordView(
                postId, userId, HttpRequestUtils.extractIpAddress(request), request.getHeader("User-Agent"));

        return ApiResponse.ok(Unit.INSTANCE);
    }
}
