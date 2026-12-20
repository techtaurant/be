package com.techtaurant.mainserver.user.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.security.SecurityConstants;
import com.techtaurant.mainserver.user.application.UserBanService;
import com.techtaurant.mainserver.user.application.UserFollowService;
import com.techtaurant.mainserver.user.application.UserReadService;
import com.techtaurant.mainserver.user.application.UserWriteService;
import com.techtaurant.mainserver.user.dto.UpdateUserRequest;
import com.techtaurant.mainserver.user.dto.UserBanListItemResponse;
import com.techtaurant.mainserver.user.dto.UserBanResponse;
import com.techtaurant.mainserver.user.dto.UserFollowResponse;
import com.techtaurant.mainserver.user.dto.UserResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.API_PREFIX + "/users")
@RequiredArgsConstructor
public class UserController implements UserControllerDocs {
    private final UserReadService userReadService;
    private final UserWriteService userWriteService;
    private final UserBanService userBanService;
    private final UserFollowService userFollowService;

    @GetMapping("/me")
    @Override
    public ApiResponse<UserResponse> getMe(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(userReadService.getMe(userId));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @PatchMapping("/me")
    @Override
    public ApiResponse<UserResponse> updateMe(
            @AuthenticationPrincipal UUID userId, @Valid @RequestBody UpdateUserRequest request) {
        return ApiResponse.ok(userWriteService.updateMe(userId, request));
    }

    @PostMapping("/{targetUserId}/ban")
    @ResponseStatus(HttpStatus.CREATED)
    @Override
    public ApiResponse<UserBanResponse> banUser(@AuthenticationPrincipal UUID userId, @PathVariable UUID targetUserId) {
        return ApiResponse.created(userBanService.banUser(userId, targetUserId));
    }

    @PostMapping("/{targetUserId}/follow")
    @ResponseStatus(HttpStatus.CREATED)
    @Override
    public ApiResponse<UserFollowResponse> followUser(
            @AuthenticationPrincipal UUID userId, @PathVariable UUID targetUserId) {
        return ApiResponse.created(userFollowService.follow(userId, targetUserId));
    }

    @GetMapping("/me/bans")
    @Override
    public ApiResponse<List<UserBanListItemResponse>> getMyBannedUsers(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.ok(userBanService.getBannedUsers(userId));
    }

    @DeleteMapping("/{targetUserId}/ban")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Override
    public void unbanUser(@AuthenticationPrincipal UUID userId, @PathVariable UUID targetUserId) {
        userBanService.unbanUser(userId, targetUserId);
    }

    @DeleteMapping("/{targetUserId}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Override
    public void unfollowUser(@AuthenticationPrincipal UUID userId, @PathVariable UUID targetUserId) {
        userFollowService.unfollow(userId, targetUserId);
    }
}
