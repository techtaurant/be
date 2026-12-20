package com.techtaurant.mainserver.user.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.post.application.PostDetailReadService;
import com.techtaurant.mainserver.post.application.PostListReadService;
import com.techtaurant.mainserver.post.dto.PostDetailResponse;
import com.techtaurant.mainserver.post.dto.PostListItemResponse;
import com.techtaurant.mainserver.post.entity.PostPeriod;
import com.techtaurant.mainserver.post.entity.PostSortType;
import com.techtaurant.mainserver.post.enums.PostStatus;
import com.techtaurant.mainserver.security.SecurityConstants;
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

@RestController
@RequestMapping(SecurityConstants.API_PREFIX + "/users/me/posts")
@Validated
@RequiredArgsConstructor
public class UserPostController implements UserPostControllerDocs {
    private final PostListReadService postListReadService;
    private final PostDetailReadService postDetailReadService;

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @GetMapping
    @Override
    public ApiResponse<CursorPageResponse<PostListItemResponse>> getMyPosts(
            @AuthenticationPrincipal UUID userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "ALL") PostPeriod period,
            @RequestParam(defaultValue = "LATEST") PostSortType sort,
            @RequestParam(required = false) UUID categoryId) {
        return ApiResponse.ok(
                postListReadService.getPosts(cursor, size, period, sort, userId, userId, categoryId, null, null));
    }

    @ApiErrorResponses(
            posts = {PostStatus.POST_NOT_FOUND},
            includeAuthenticationErrors = true)
    @GetMapping("/{postId}")
    @Override
    public ApiResponse<PostDetailResponse> getMyPostDetail(
            @AuthenticationPrincipal UUID userId, @PathVariable UUID postId) {
        return ApiResponse.ok(postDetailReadService.getMyPostDetail(postId, userId));
    }
}
