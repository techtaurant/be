package com.techtaurant.mainserver.security.jwt;

import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * JWT 토큰에서 추출한 Claims 정보
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class JwtClaims {
    /** 사용자 ID */
    @NonNull
    UUID userId;

    /** 사용자 권한 (예: "ROLE_USER", "ROLE_ADMIN") */
    @NonNull
    String role;

    /** 영구 토큰 여부 */
    boolean isPermanent;
}
