package com.techtaurant.mainserver.security.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.status.DefaultStatus;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorCodeResponses;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Tag(name = "인증", description = "인증 API")
public interface AuthOpenApiControllerDocs {
    @Operation(summary = "토큰 갱신", description = "Refresh Token을 사용하여 새로운 Access Token과 Refresh Token을 발급받습니다")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "토큰 갱신 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = JwtStatus.class,
                values = {
                    "INVALID_REFRESH_TOKEN",
                    "MISSING_REFRESH_TOKEN",
                    "REFRESH_TOKEN_EXPIRED",
                    "INVALID_TOKEN",
                    "MALFORMED_TOKEN",
                    "UNSUPPORTED_TOKEN",
                }),
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"}),
    })
    ApiResponse<Unit> refresh(HttpServletRequest request, HttpServletResponse response);

    @Operation(summary = "로그아웃", description = "요청에 실려 온 Refresh Token의 세션만 폐기하고 인증 쿠키를 삭제합니다. 다른 기기의 로그인은 유지됩니다")
    @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "로그아웃 성공")
    @ApiErrorCodeResponses({
        @ApiErrorCodeResponse(
                statusType = DefaultStatus.class,
                values = {"UNKNOWN_EXCEPTION"}),
    })
    ApiResponse<Unit> logout(HttpServletRequest request, HttpServletResponse response);
}
