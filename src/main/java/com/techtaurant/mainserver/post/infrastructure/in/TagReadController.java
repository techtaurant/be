package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.post.application.TagReadService;
import com.techtaurant.mainserver.post.dto.TagResponse;
import com.techtaurant.mainserver.security.SecurityConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.OPEN_API_PREFIX + "/tags")
@RequiredArgsConstructor
public class TagReadController implements TagReadControllerDocs {
    private final TagReadService tagReadService;

    @ApiErrorResponses
    @GetMapping
    @Override
    public ApiResponse<CursorPageResponse<TagResponse>> getTags(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(tagReadService.getTagsWithPostCount(name, cursor, size));
    }
}
