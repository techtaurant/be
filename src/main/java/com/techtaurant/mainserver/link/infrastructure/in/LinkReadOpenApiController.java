package com.techtaurant.mainserver.link.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.link.application.LinkReadService;
import com.techtaurant.mainserver.link.dto.LinkContentDetailResponse;
import com.techtaurant.mainserver.link.dto.LinkContentListItemResponse;
import com.techtaurant.mainserver.link.enums.LinkPeriod;
import com.techtaurant.mainserver.link.enums.LinkSortType;
import com.techtaurant.mainserver.security.SecurityConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.OPEN_API_PREFIX + "/links")
@Validated
@RequiredArgsConstructor
public class LinkReadOpenApiController implements LinkReadOpenApiControllerDocs {
    private final LinkReadService linkReadService;

    @ApiErrorResponses(includeValidationError = true)
    @GetMapping
    @Override
    public ApiResponse<CursorPageResponse<LinkContentListItemResponse>> getLinkContents(
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "PUBLISHED") LinkSortType sort,
            @RequestParam(defaultValue = "ALL") LinkPeriod period,
            @RequestParam(required = false) UUID sourceCompanyUserId,
            @RequestParam(required = false) String tag) {
        return ApiResponse.ok(
                linkReadService.getPublicLinkContents(cursor, size, sort, period, sourceCompanyUserId, tag));
    }

    @GetMapping("/{linkId}")
    @Override
    public ApiResponse<LinkContentDetailResponse> getLinkContentDetail(@PathVariable UUID linkId) {
        return ApiResponse.ok(linkReadService.getPublicLinkContentDetail(linkId));
    }
}
