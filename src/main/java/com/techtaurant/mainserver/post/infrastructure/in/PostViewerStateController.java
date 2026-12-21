package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.post.application.PostViewerStateReadService;
import com.techtaurant.mainserver.post.dto.PostViewerStateResponse;
import com.techtaurant.mainserver.security.SecurityConstants;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.API_PREFIX + "/posts")
@Validated
@RequiredArgsConstructor
public class PostViewerStateController implements PostViewerStateControllerDocs {
    private final PostViewerStateReadService postViewerStateReadService;

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @GetMapping("/me/states")
    @Override
    public ApiResponse<List<PostViewerStateResponse>> getPostViewerStates(
            @AuthenticationPrincipal UUID userId, @RequestParam @Size(max = 100) List<UUID> postIds) {
        return ApiResponse.ok(postViewerStateReadService.getPostViewerStates(userId, postIds));
    }
}
