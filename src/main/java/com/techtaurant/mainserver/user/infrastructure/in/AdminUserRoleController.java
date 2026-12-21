package com.techtaurant.mainserver.user.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.security.SecurityConstants;
import com.techtaurant.mainserver.user.application.UserWriteService;
import com.techtaurant.mainserver.user.dto.UpdateUserRoleRequest;
import com.techtaurant.mainserver.user.dto.UpdateUserRoleResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.ADMIN_API_PREFIX + "/users")
@RequiredArgsConstructor
public class AdminUserRoleController implements AdminUserRoleControllerDocs {
    private final UserWriteService userWriteService;

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @PatchMapping("/{targetUserId}/role")
    @Override
    public ApiResponse<UpdateUserRoleResponse> updateUserRole(
            @PathVariable UUID targetUserId, @Valid @RequestBody UpdateUserRoleRequest request) {
        return ApiResponse.ok(userWriteService.updateUserRole(targetUserId, request.getRole()));
    }
}
