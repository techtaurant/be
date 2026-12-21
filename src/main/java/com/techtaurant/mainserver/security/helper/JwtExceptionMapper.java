package com.techtaurant.mainserver.security.helper;

import com.techtaurant.mainserver.security.jwt.JwtStatus;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.SecurityException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class JwtExceptionMapper {
    private static final Logger log = LoggerFactory.getLogger(JwtExceptionMapper.class);

    private JwtExceptionMapper() {}

    public static JwtStatus mapToJwtStatus(Exception e) {
        if (e instanceof MalformedJwtException) {
            return JwtStatus.MALFORMED_TOKEN;
        } else if (e instanceof UnsupportedJwtException) {
            return JwtStatus.UNSUPPORTED_TOKEN;
        } else if (e instanceof SecurityException) {
            // 다른 시크릿으로 서명된 토큰은 형식이 멀쩡해 서명 검증에서만 걸린다.
            // 재발급으로 되살릴 수 없는 실패이므로 401로 알리고 쿠키까지 걷어내야
            // 남아 있는 옛 토큰이 인증을 계속 가로채는 상태에서 빠져나올 수 있다.
            return JwtStatus.INVALID_TOKEN;
        } else if (e instanceof IllegalArgumentException) {
            return JwtStatus.INVALID_TOKEN;
        } else {
            log.error("Unknown JWT error: {}", e.getMessage(), e);
            return JwtStatus.UNKNOWN_ERROR;
        }
    }
}
