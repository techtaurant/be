package com.techtaurant.mainserver.security.jwt;

import com.google.common.base.Suppliers;
import com.techtaurant.mainserver.user.enums.UserRole;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import javax.crypto.SecretKey;
import lombok.SneakyThrows;
import org.springframework.stereotype.Component;

@Component
public class JwtTokenProvider {
    private final JwtProperties jwtProperties;

    private final Supplier<SecretKey> secretKey;

    public JwtTokenProvider(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
        this.secretKey = Suppliers.memoize(
                () -> Keys.hmacShaKeyFor(jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8)));
    }

    public String createAccessToken(UUID userId, UserRole role) {
        Instant now = Instant.now();
        Instant expiryAt = now.plusMillis(jwtProperties.getAccessTokenExpireMs());

        return Jwts.builder()
                .subject(userId.toString())
                .claim(JwtConstants.ROLE_CLAIM, role.getKey())
                .claim(JwtConstants.PERMANENT_CLAIM, JwtConstants.EXPIRING_ACCESS_TOKEN_IS_PERMANENT)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiryAt))
                .signWith(secretKey.get())
                .compact();
    }

    public String createPermanentAccessToken(UUID userId, UserRole role) {
        Instant now = Instant.now();

        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(userId.toString())
                .claim(JwtConstants.ROLE_CLAIM, role.getKey())
                .claim(JwtConstants.PERMANENT_CLAIM, JwtConstants.PERMANENT_ACCESS_TOKEN_IS_PERMANENT)
                .issuedAt(Date.from(now))
                .signWith(secretKey.get())
                .compact();
    }

    public String createRefreshToken(UUID userId) {
        return createToken(userId, jwtProperties.getRefreshTokenExpireMs());
    }

    private String createToken(UUID userId, long expiration) {
        Instant now = Instant.now();
        Instant expiryAt = now.plusMillis(expiration);

        return Jwts.builder()
                .subject(userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiryAt))
                .signWith(secretKey.get())
                .compact();
    }

    /**
     * RefreshToken을 검증하고 userId를 추출합니다.
     * 한 번의 파싱으로 검증과 추출을 동시에 수행하여 성능을 최적화합니다.
     *
     * @param token RefreshToken
     * @return 토큰에서 추출한 userId
     * @throws ExpiredJwtException 토큰이 만료된 경우
     * @throws UnsupportedJwtException 지원하지 않는 토큰 형식인 경우
     * @throws MalformedJwtException 잘못된 형식의 토큰인 경우
     * @throws SecurityException 서명 검증에 실패한 경우
     */
    public UUID validateAndGetRefreshTokenUserId(String token) {
        Claims claims = getClaims(token);

        return UUID.fromString(claims.getSubject());
    }

    /**
     * AccessToken을 검증하고 Claims를 추출합니다.
     *
     * userId와 role, 영구 토큰 여부를 포함한 Claims 객체를 반환합니다.
     *
     * @param token AccessToken
     * @return JWT에서 추출한 Claims (userId + role + 영구 토큰 여부)
     * @throws ExpiredJwtException 토큰이 만료된 경우
     * @throws UnsupportedJwtException 지원하지 않는 토큰 형식인 경우
     * @throws MalformedJwtException 잘못된 형식의 토큰인 경우
     * @throws SecurityException 서명 검증에 실패한 경우
     */
    public JwtClaims validateAndGetClaims(String token) {
        Claims claims = getClaims(token);

        UUID userId = UUID.fromString(claims.getSubject());
        String role = Objects.requireNonNull((String) claims.get(JwtConstants.ROLE_CLAIM));
        boolean isPermanent = claims.get(JwtConstants.PERMANENT_CLAIM) instanceof Boolean permanentClaim
                ? permanentClaim
                : JwtConstants.EXPIRING_ACCESS_TOKEN_IS_PERMANENT;
        return JwtClaims.builder()
                .userId(userId)
                .role(role)
                .isPermanent(isPermanent)
                .build();
    }

    @SneakyThrows(NoSuchAlgorithmException.class)
    public String hashToken(String token) {
        byte[] digest = MessageDigest.getInstance(JwtConstants.TOKEN_HASH_ALGORITHM)
                .digest(token.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }

    private Claims getClaims(String token) {
        return Jwts.parser()
                .verifyWith(secretKey.get())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
