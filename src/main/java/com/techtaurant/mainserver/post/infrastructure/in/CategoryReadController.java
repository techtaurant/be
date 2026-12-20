package com.techtaurant.mainserver.post.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.post.application.CategoryReadService;
import com.techtaurant.mainserver.post.dto.CategoryResponse;
import com.techtaurant.mainserver.security.SecurityConstants;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.OPEN_API_PREFIX + "/users/{userId}/categories")
@RequiredArgsConstructor
public class CategoryReadController implements CategoryReadControllerDocs {
    private final CategoryReadService categoryReadService;

    @ApiErrorResponses
    @GetMapping
    @Override
    public ApiResponse<List<CategoryResponse>> searchCategories(
            @PathVariable UUID userId, @RequestParam(required = false) String path) {
        return ApiResponse.ok(categoryReadService.searchByPath(userId, path));
    }
}
