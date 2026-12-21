package com.techtaurant.mainserver.link.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.common.util.HttpRequestUtils;
import com.techtaurant.mainserver.link.application.LinkViewLogService;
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
@RequestMapping(SecurityConstants.OPEN_API_PREFIX + "/links")
@Validated
@RequiredArgsConstructor
public class LinkViewLogOpenApiController implements LinkViewLogOpenApiControllerDocs {
    private final LinkViewLogService linkViewLogService;

    @ApiErrorResponses
    @PostMapping("/{linkId}/view-logs")
    @Override
    public ApiResponse<Unit> recordLinkView(
            @PathVariable UUID linkId, HttpServletRequest request, @AuthenticationPrincipal UUID userId) {
        linkViewLogService.recordView(
                linkId, userId, HttpRequestUtils.extractIpAddress(request), request.getHeader("User-Agent"));

        return ApiResponse.ok(Unit.INSTANCE);
    }
}
