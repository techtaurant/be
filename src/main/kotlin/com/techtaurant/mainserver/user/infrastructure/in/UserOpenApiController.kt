package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.dto.CursorPageResponse
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses
import com.techtaurant.mainserver.post.application.PostListReadService
import com.techtaurant.mainserver.post.dto.PostListItemResponse
import com.techtaurant.mainserver.post.entity.PostPeriod
import com.techtaurant.mainserver.post.entity.PostPublishTarget
import com.techtaurant.mainserver.post.entity.PostSortType
import com.techtaurant.mainserver.security.SecurityConstants
import com.techtaurant.mainserver.user.application.UserFollowService
import com.techtaurant.mainserver.user.application.UserProfileImageReadService
import com.techtaurant.mainserver.user.application.UserProfileReadService
import com.techtaurant.mainserver.user.application.UserReadService
import com.techtaurant.mainserver.user.dto.UserFollowCountResponse
import com.techtaurant.mainserver.user.dto.UserFollowListItemResponse
import com.techtaurant.mainserver.user.dto.UserProfileImageResponse
import com.techtaurant.mainserver.user.dto.UserProfileResponse
import com.techtaurant.mainserver.user.dto.UserResponse
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.validation.annotation.Validated
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@RestController
@RequestMapping("${SecurityConstants.OPEN_API_PREFIX}/users")
@Validated
class UserOpenApiController(
    private val userReadService: UserReadService,
    private val userFollowService: UserFollowService,
    private val postListReadService: PostListReadService,
    private val userProfileImageReadService: UserProfileImageReadService,
    private val userProfileReadService: UserProfileReadService,
) : UserOpenApiControllerDocs {
    @ApiErrorResponses(includeValidationError = true)
    @GetMapping("/search")
    override fun searchByName(
        @NotBlank
        @RequestParam name: String,
    ): ApiResponse<List<UserResponse>> {
        return ApiResponse.ok(userReadService.searchByName(name))
    }

    @GetMapping("/profile-images")
    override fun getUserProfileImages(
        @RequestParam @Size(max = 100) userIds: List<UUID>,
    ): ApiResponse<List<UserProfileImageResponse>> {
        return ApiResponse.ok(userProfileImageReadService.getUserProfileImages(userIds))
    }

    @GetMapping("/{userId}")
    override fun getUserProfile(
        @PathVariable userId: UUID,
        @AuthenticationPrincipal viewerId: UUID?,
    ): ApiResponse<UserProfileResponse> {
        return ApiResponse.ok(userProfileReadService.getUserProfile(userId, viewerId))
    }

    @GetMapping("/{userId}/follow-counts")
    override fun getFollowCounts(
        @PathVariable userId: UUID,
    ): ApiResponse<UserFollowCountResponse> {
        return ApiResponse.ok(userFollowService.getFollowCounts(userId))
    }

    @GetMapping("/{userId}/followings")
    override fun getFollowings(
        @PathVariable userId: UUID,
    ): ApiResponse<List<UserFollowListItemResponse>> {
        return ApiResponse.ok(userFollowService.getFollowings(userId))
    }

    @GetMapping("/{userId}/followers")
    override fun getFollowers(
        @PathVariable userId: UUID,
    ): ApiResponse<List<UserFollowListItemResponse>> {
        return ApiResponse.ok(userFollowService.getFollowers(userId))
    }

    @GetMapping("/{userId}/posts")
    override fun getPostsByUserId(
        @PathVariable userId: UUID,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(100) size: Int,
        @RequestParam(defaultValue = "ALL") period: PostPeriod,
        @RequestParam(defaultValue = "LATEST") sort: PostSortType,
        @RequestParam(required = false) categoryId: UUID?,
        @RequestParam(required = false) publishTarget: PostPublishTarget?,
        @AuthenticationPrincipal currentUserId: UUID?,
    ): ApiResponse<CursorPageResponse<PostListItemResponse>> {
        return ApiResponse.ok(
            postListReadService.getPosts(
                cursor = cursor,
                size = size,
                period = period,
                sortType = sort,
                authorId = userId,
                categoryId = categoryId,
                publishTarget = publishTarget,
                currentUserId = currentUserId,
            ),
        )
    }
}
