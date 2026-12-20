package com.techtaurant.mainserver.security.service;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.helper.JwtExceptionMapper;
import com.techtaurant.mainserver.security.infrastructure.out.RefreshTokenStore;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtStatus;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import io.jsonwebtoken.ExpiredJwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TokenRefreshService {
    private final CookieHelper cookieHelper;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenStore refreshTokenStore;
    private final UserRepository userRepository;

    @Transactional
    public void execute(HttpServletRequest request, HttpServletResponse response) {
        List<String> refreshTokenCandidates = cookieHelper.getCookies(request, JwtConstants.REFRESH_TOKEN_COOKIE);
        if (refreshTokenCandidates.isEmpty()) {
            throw new ApiException(JwtStatus.MISSING_REFRESH_TOKEN);
        }

        ReissuableSession session = resolveReissuableSession(refreshTokenCandidates);

        // 권한 변경이 재발급에 반영되도록 최신 사용자를 다시 읽는다
        User user = userRepository
                .findById(session.getUserId())
                .orElseThrow(() -> new ApiException(JwtStatus.INVALID_REFRESH_TOKEN));

        String newAccessToken = jwtTokenProvider.createAccessToken(session.getUserId(), user.getRole());
        String newRefreshToken = jwtTokenProvider.createRefreshToken(session.getUserId());

        // 사용한 토큰만 폐기하고 새 토큰을 더해 다른 기기의 세션을 남긴다
        refreshTokenStore.delete(session.getUserId(), session.getRefreshToken());
        refreshTokenStore.save(session.getUserId(), newRefreshToken);

        cookieHelper.addAuthCookie(request, response, JwtConstants.ACCESS_TOKEN_COOKIE, newAccessToken);
        cookieHelper.addAuthCookie(request, response, JwtConstants.REFRESH_TOKEN_COOKIE, newRefreshToken);
    }

    /**
     * 브라우저는 Path가 다르면 이름이 같은 refreshToken 쿠키를 각각 보관해 한 요청에 함께 싣습니다.
     * 첫 쿠키만 읽으면 남아 있던 옛 토큰이 재발급을 가로채고, 재발급이 실패하면 새 쿠키를 내려보내
     * 옛 쿠키를 걷어낼 기회도 오지 않으므로 자력으로 회복할 수 없는 상태에 갇힙니다.
     * 그래서 저장소가 인정하는 토큰을 찾을 때까지 후보를 훑습니다.
     *
     * 후보가 모두 실패하면 만료를 다른 실패보다 우선해 알립니다.
     * 만료만이 재로그인이 필요한 시점을 클라이언트에게 정확히 알려주는 실패이기 때문입니다.
     */
    private ReissuableSession resolveReissuableSession(List<String> refreshTokenCandidates) {
        boolean hasExpiredToken = false;
        JwtStatus lastRejection = null;

        for (String refreshToken : refreshTokenCandidates) {
            UUID userId;
            try {
                userId = jwtTokenProvider.validateAndGetRefreshTokenUserId(refreshToken);
            } catch (ExpiredJwtException e) {
                hasExpiredToken = true;
                continue;
            } catch (Exception e) {
                lastRejection = JwtExceptionMapper.mapToJwtStatus(e);
                continue;
            }

            if (refreshTokenStore.exists(userId, refreshToken)) {
                return ReissuableSession.builder()
                        .userId(userId)
                        .refreshToken(refreshToken)
                        .build();
            }

            lastRejection = JwtStatus.INVALID_REFRESH_TOKEN;
        }

        JwtStatus rejectionStatus;
        if (hasExpiredToken) {
            rejectionStatus = JwtStatus.REFRESH_TOKEN_EXPIRED;
        } else if (lastRejection != null) {
            rejectionStatus = lastRejection;
        } else {
            rejectionStatus = JwtStatus.INVALID_REFRESH_TOKEN;
        }
        throw new ApiException(rejectionStatus);
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    private static class ReissuableSession {
        @NonNull
        UUID userId;

        @NonNull
        String refreshToken;
    }
}
