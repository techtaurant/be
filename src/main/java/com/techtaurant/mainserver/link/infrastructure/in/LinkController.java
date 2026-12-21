package com.techtaurant.mainserver.link.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.link.application.LinkLikeLogService;
import com.techtaurant.mainserver.link.application.LinkReadLogService;
import com.techtaurant.mainserver.link.application.LinkSaveService;
import com.techtaurant.mainserver.link.dto.RecordLinkLikeRequest;
import com.techtaurant.mainserver.link.dto.RecordLinkReadRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api")
@RequiredArgsConstructor
public class LinkController implements LinkControllerDocs {
    private final LinkSaveService linkSaveService;
    private final LinkReadLogService linkReadLogService;
    private final LinkLikeLogService linkLikeLogService;

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @PostMapping("/links/{linkId}/save")
    @ResponseStatus(HttpStatus.CREATED)
    @Override
    public ApiResponse<Unit> saveLink(@AuthenticationPrincipal UUID userId, @PathVariable UUID linkId) {
        linkSaveService.save(linkId, userId);
        return ApiResponse.created(Unit.INSTANCE);
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @DeleteMapping("/links/{linkId}/save")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Override
    public void unsaveLink(@AuthenticationPrincipal UUID userId, @PathVariable UUID linkId) {
        linkSaveService.unsave(linkId, userId);
    }

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @PostMapping("/links/{linkId}/read-logs")
    @Override
    public ApiResponse<Unit> toggleReadStatus(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID linkId,
            @Valid @RequestBody RecordLinkReadRequest request) {
        linkReadLogService.toggleReadStatus(linkId, userId, request.getIsRead());
        return ApiResponse.ok(Unit.INSTANCE);
    }

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @PostMapping("/links/{linkId}/like")
    @Override
    public ApiResponse<Unit> recordLike(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID linkId,
            @Valid @RequestBody RecordLinkLikeRequest request) {
        linkLikeLogService.recordLike(linkId, userId, request.getLikeStatus());
        return ApiResponse.ok(Unit.INSTANCE);
    }
}
