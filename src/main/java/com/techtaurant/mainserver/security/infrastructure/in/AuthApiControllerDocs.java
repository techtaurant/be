package com.techtaurant.mainserver.security.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponses;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;

@Tag(name = "인증", description = "인증 API")
public interface AuthApiControllerDocs {
    @Operation(
            summary = "로그아웃 (deprecated)",
            description = "인증 쿠키만 삭제합니다. 서버에 남은 로그인 기록은 만료될 때까지 유지되므로, "
                    + "그 기기의 세션까지 끊으려면 POST /open-api/auth/logout을 사용하세요",
            deprecated = true)
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "로그아웃 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {"AUTHENTICATION_REQUIRED"}),
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"}),
    })
    ApiResponse<Unit> logout(HttpServletResponse response);
}
