package com.techtaurant.mainserver.post.infrastructure.in;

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
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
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
@RequestMapping("/open-api/posts")
@Validated
@RequiredArgsConstructor
public class PostReadOpenApiController implements PostReadOpenApiControllerDocs {
    private final PostListReadService postListReadService;
    private final PostDetailReadService postDetailReadService;

    @ApiErrorResponses(includeValidationError = true)
    @GetMapping
    @Override
    public ApiResponse<CursorPageResponse<PostListItemResponse>> getPosts(
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "ALL") PostPeriod period,
            @RequestParam(defaultValue = "LATEST") PostSortType sort,
            @RequestParam(required = false) UUID authorId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) List<UUID> tagIds,
            @RequestParam(required = false) @Size(min = 2, max = 100) @Pattern(regexp = "(?s).*\\S.*") String keyword,
            @AuthenticationPrincipal UUID currentUserId) {
        return ApiResponse.ok(postListReadService.getPosts(
                cursor, size, period, sort, currentUserId, authorId, categoryId, tagIds, keyword));
    }

    @ApiErrorResponses(posts = {PostStatus.POST_NOT_FOUND})
    @GetMapping("/{postId}")
    @Override
    public ApiResponse<PostDetailResponse> getPostDetail(
            @PathVariable UUID postId, @AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(postDetailReadService.getPostDetail(postId, userId));
    }
}
