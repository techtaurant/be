package com.techtaurant.mainserver.user.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.post.application.PostListReadService;
import com.techtaurant.mainserver.post.dto.PostListItemResponse;
import com.techtaurant.mainserver.post.entity.PostPeriod;
import com.techtaurant.mainserver.post.entity.PostSortType;
import com.techtaurant.mainserver.security.SecurityConstants;
import com.techtaurant.mainserver.user.application.UserFollowService;
import com.techtaurant.mainserver.user.application.UserProfileImageReadService;
import com.techtaurant.mainserver.user.application.UserReadService;
import com.techtaurant.mainserver.user.dto.UserFollowCountResponse;
import com.techtaurant.mainserver.user.dto.UserFollowListItemResponse;
import com.techtaurant.mainserver.user.dto.UserProfileImageResponse;
import com.techtaurant.mainserver.user.dto.UserResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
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
@RequestMapping(SecurityConstants.OPEN_API_PREFIX + "/users")
@Validated
@RequiredArgsConstructor
public class UserOpenApiController implements UserOpenApiControllerDocs {
    private final UserReadService userReadService;
    private final UserFollowService userFollowService;
    private final PostListReadService postListReadService;
    private final UserProfileImageReadService userProfileImageReadService;

    @ApiErrorResponses(includeValidationError = true)
    @GetMapping("/search")
    @Override
    public ApiResponse<List<UserResponse>> searchByName(@NotBlank @RequestParam String name) {
        return ApiResponse.ok(userReadService.searchByName(name));
    }

    @GetMapping("/profile-images")
    @Override
    public ApiResponse<List<UserProfileImageResponse>> getUserProfileImages(
            @RequestParam @Size(max = 100) List<UUID> userIds) {
        return ApiResponse.ok(userProfileImageReadService.getUserProfileImages(userIds));
    }

    @GetMapping("/{userId}/follow-counts")
    @Override
    public ApiResponse<UserFollowCountResponse> getFollowCounts(@PathVariable UUID userId) {
        return ApiResponse.ok(userFollowService.getFollowCounts(userId));
    }

    @GetMapping("/{userId}/followings")
    @Override
    public ApiResponse<List<UserFollowListItemResponse>> getFollowings(@PathVariable UUID userId) {
        return ApiResponse.ok(userFollowService.getFollowings(userId));
    }

    @GetMapping("/{userId}/followers")
    @Override
    public ApiResponse<List<UserFollowListItemResponse>> getFollowers(@PathVariable UUID userId) {
        return ApiResponse.ok(userFollowService.getFollowers(userId));
    }

    @GetMapping("/{userId}/posts")
    @Override
    public ApiResponse<CursorPageResponse<PostListItemResponse>> getPostsByUserId(
            @PathVariable UUID userId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "ALL") PostPeriod period,
            @RequestParam(defaultValue = "LATEST") PostSortType sort,
            @RequestParam(required = false) UUID categoryId,
            @AuthenticationPrincipal UUID currentUserId) {
        return ApiResponse.ok(postListReadService.getPosts(
                cursor, size, period, sort, currentUserId, userId, categoryId, null, null));
    }
}
