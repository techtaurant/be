package com.techtaurant.mainserver.security.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.techtaurant.mainserver.security.jwt.JwtProperties;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.enums.UserRole;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.SignatureException;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JwtExceptionMapperTest {
    @Test
    @DisplayName("MalformedJwtException은 MALFORMED_TOKEN으로 매핑")
    void map_MalformedJwtException_to_MALFORMED_TOKEN() {
        JwtStatus status = JwtExceptionMapper.mapToJwtStatus(new MalformedJwtException("malformed"));
        assertEquals(JwtStatus.MALFORMED_TOKEN, status);
    }

    @Test
    @DisplayName("UnsupportedJwtException은 UNSUPPORTED_TOKEN으로 매핑")
    void map_UnsupportedJwtException_to_UNSUPPORTED_TOKEN() {
        JwtStatus status = JwtExceptionMapper.mapToJwtStatus(new UnsupportedJwtException("unsupported"));
        assertEquals(JwtStatus.UNSUPPORTED_TOKEN, status);
    }

    @Test
    @DisplayName("IllegalArgumentException은 INVALID_TOKEN으로 매핑")
    void map_IllegalArgumentException_to_INVALID_TOKEN() {
        JwtStatus status = JwtExceptionMapper.mapToJwtStatus(new IllegalArgumentException("invalid"));
        assertEquals(JwtStatus.INVALID_TOKEN, status);
    }

    @Test
    @DisplayName("서명 검증 실패는 INVALID_TOKEN으로 매핑")
    void map_SignatureException_to_INVALID_TOKEN() {
        JwtStatus status = JwtExceptionMapper.mapToJwtStatus(new SignatureException("signature mismatch"));
        assertEquals(JwtStatus.INVALID_TOKEN, status);
    }

    /**
     * 예외 타입을 손으로 넣는 검증만으로는 실제 토큰이 어떤 예외를 던지는지 알 수 없어,
     * 다른 시크릿으로 서명된 진짜 토큰을 넣어 매핑 결과까지 한 번에 확인한다.
     */
    @Test
    @DisplayName("다른 시크릿으로 서명된 진짜 토큰은 INVALID_TOKEN으로 매핑")
    void map_token_signed_with_another_secret_to_INVALID_TOKEN() {
        String tokenFromAnotherServer = providerWithSecret("another-server-jwt-secret-key-minimum-256-bits-for-hs256")
                .createAccessToken(UUID.randomUUID(), UserRole.USER);
        JwtTokenProvider thisServer = providerWithSecret("this-server-jwt-secret-key-minimum-256-bits-for-hs256");

        Exception thrown = assertThrows(Exception.class, () -> thisServer.validateAndGetClaims(tokenFromAnotherServer));

        assertEquals(JwtStatus.INVALID_TOKEN, JwtExceptionMapper.mapToJwtStatus(thrown));
    }

    @Test
    @DisplayName("알 수 없는 예외는 UNKNOWN_ERROR로 매핑")
    void map_unknown_exception_to_UNKNOWN_ERROR() {
        JwtStatus status = JwtExceptionMapper.mapToJwtStatus(new RuntimeException("unknown"));
        assertEquals(JwtStatus.UNKNOWN_ERROR, status);
    }

    private JwtTokenProvider providerWithSecret(String secret) {
        return new JwtTokenProvider(JwtProperties.builder().secret(secret).build());
    }
}
