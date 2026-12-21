package com.techtaurant.mainserver.security.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.status.StatusMessageResolver;
import com.techtaurant.mainserver.security.SecurityConstants;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * 인증되지 않은 사용자가 보호된 리소스에 접근할 때 호출되는 핸들러
 * Spring Security 필터 체인에서 인증 실패 시 공통 에러 응답을 반환
 */
@Component
@RequiredArgsConstructor
public class CustomAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private final ObjectMapper objectMapper;
    private final StatusMessageResolver statusMessageResolver;

    @Override
    public void commence(
            HttpServletRequest request, HttpServletResponse response, AuthenticationException authException) {
        // Request Attribute에서 JWT 예외 정보 확인
        Object errorAttribute = request.getAttribute(SecurityConstants.ERROR_ATTRIBUTE);
        JwtStatus jwtStatus =
                errorAttribute instanceof JwtStatus rejectedStatus ? rejectedStatus : JwtStatus.AUTHENTICATION_REQUIRED;

        writeError(request, response, jwtStatus);
    }

    /**
     * 인증 실패 응답을 작성합니다.
     * 인가 계층이 요청을 통과시켜 이 핸들러까지 오지 않는 경로에서도 같은 응답 형식을 쓰기 위해 분리했습니다.
     */
    @SneakyThrows(IOException.class)
    public void writeError(HttpServletRequest request, HttpServletResponse response, JwtStatus jwtStatus) {
        ApiResponse<Object> errorResponse =
                ApiResponse.error(jwtStatus, statusMessageResolver.resolve(jwtStatus, request));

        response.setStatus(jwtStatus.getHttpStatusCode());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
    }
}
