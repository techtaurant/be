package com.techtaurant.mainserver.security.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.status.StatusMessageResolver;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * 인증된 사용자가 권한이 없는 리소스에 접근할 때 호출되는 핸들러
 * Spring Security 필터 체인에서 인가 실패 시 공통 에러 응답을 반환
 */
@Component
@RequiredArgsConstructor
public class CustomAccessDeniedHandler implements AccessDeniedHandler {
    private final ObjectMapper objectMapper;
    private final StatusMessageResolver statusMessageResolver;

    @Override
    public void handle(
            HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)
            throws IOException {
        JwtStatus jwtStatus = JwtStatus.ACCESS_DENIED;
        ApiResponse<Object> errorResponse =
                ApiResponse.error(jwtStatus, statusMessageResolver.resolve(jwtStatus, request));

        response.setStatus(jwtStatus.getHttpStatusCode());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
    }
}
