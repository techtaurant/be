package com.techtaurant.mainserver.security.oauth.handler;

import com.techtaurant.mainserver.common.exception.ApiException;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.infrastructure.out.RefreshTokenStore;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.security.oauth.CustomOAuth2User;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserStatus;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {
    private final JwtTokenProvider jwtTokenProvider;
    private final CookieHelper cookieHelper;
    private final RefreshTokenStore refreshTokenStore;
    private final OAuth2RedirectResolver redirectResolver;

    @Transactional
    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request, HttpServletResponse response, Authentication authentication)
            throws IOException {
        CustomOAuth2User customOAuth2User = (CustomOAuth2User) authentication.getPrincipal();
        User user = customOAuth2User.getUser();
        UUID userId = user.getId();
        if (userId == null) {
            throw new ApiException(UserStatus.ID_NOT_FOUND);
        }

        // AccessToken에 권한 포함하여 생성
        String accessToken = jwtTokenProvider.createAccessToken(userId, user.getRole());
        String refreshToken = jwtTokenProvider.createRefreshToken(userId);

        refreshTokenStore.save(userId, refreshToken);

        cookieHelper.addAuthCookie(request, response, JwtConstants.ACCESS_TOKEN_COOKIE, accessToken);
        cookieHelper.addAuthCookie(request, response, JwtConstants.REFRESH_TOKEN_COOKIE, refreshToken);

        String redirectUrl = redirectResolver.resolveSuccessRedirectUrl(request);
        response.sendRedirect(redirectUrl);
    }
}
