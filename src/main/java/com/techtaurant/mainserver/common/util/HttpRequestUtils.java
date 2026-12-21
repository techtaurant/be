package com.techtaurant.mainserver.common.util;

import jakarta.servlet.http.HttpServletRequest;

/**
 * HTTP 요청 관련 유틸리티
 */
public final class HttpRequestUtils {
    private HttpRequestUtils() {}

    /**
     * 클라이언트의 IP 주소를 추출합니다.
     * 프록시를 거친 경우 X-Forwarded-For 헤더에서 원본 IP를 추출하고,
     * 그렇지 않으면 request.remoteAddr를 사용합니다.
     *
     * @param request HTTP 요청
     * @return 클라이언트 IP 주소
     */
    public static String extractIpAddress(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !UnicodeWhitespace.isBlank(xForwardedFor)) {
            return UnicodeWhitespace.trim(xForwardedFor.split(",", -1)[0]);
        } else {
            return request.getRemoteAddr();
        }
    }
}
