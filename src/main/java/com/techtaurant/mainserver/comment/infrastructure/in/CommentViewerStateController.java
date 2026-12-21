package com.techtaurant.mainserver.comment.infrastructure.in;

import com.techtaurant.mainserver.comment.application.CommentViewerStateReadService;
import com.techtaurant.mainserver.comment.dto.CommentViewerStateResponse;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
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
@RequestMapping(SecurityConstants.API_PREFIX + "/comments")
@Validated
@RequiredArgsConstructor
public class CommentViewerStateController implements CommentViewerStateControllerDocs {
    private final CommentViewerStateReadService commentViewerStateReadService;

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @GetMapping("/me/states")
    @Override
    public ApiResponse<List<CommentViewerStateResponse>> getCommentViewerStates(
            @AuthenticationPrincipal UUID userId, @RequestParam @Size(max = 100) List<UUID> commentIds) {
        return ApiResponse.ok(commentViewerStateReadService.getCommentViewerStates(userId, commentIds));
    }
}
