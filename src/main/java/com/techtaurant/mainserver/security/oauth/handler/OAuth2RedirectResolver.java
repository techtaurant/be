package com.techtaurant.mainserver.security.oauth.handler;

import com.techtaurant.mainserver.common.util.UnicodeWhitespace;
import com.techtaurant.mainserver.security.config.CorsProperties;
import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.oauth.repository.HttpCookieOAuth2AuthorizationRequestRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;

/**
 * OAuth2 인증 완료 후 리다이렉트할 URL을 결정한다.
 * 프론트가 전달한 성공/실패 URI를 우선 사용하고, 허용 origin만 통과시켜 오픈 리다이렉트 공격을 방지한다.
 */
@Component
public class OAuth2RedirectResolver {
    private static final Logger logger = LoggerFactory.getLogger(OAuth2RedirectResolver.class);

    public static final String DEFAULT_SUCCESS_REDIRECT_URI = "/oauth/callback";
    public static final String DEFAULT_FAILURE_REDIRECT_URI = "/oauth/error";
    private static final String DEFAULT_ORIGIN = "http://localhost:3000";

    private final CookieHelper cookieHelper;
    private final CorsProperties corsProperties;
    private final List<String> allowedOriginPatterns;
    private final CorsConfiguration corsConfiguration;

    public OAuth2RedirectResolver(CookieHelper cookieHelper, CorsProperties corsProperties) {
        this.cookieHelper = cookieHelper;
        this.corsProperties = corsProperties;
        this.allowedOriginPatterns = corsProperties.getParsedAllowedOriginPatterns();
        this.corsConfiguration = corsProperties.createCorsConfiguration();
    }

    public String resolveSuccessRedirectUrl(HttpServletRequest request) {
        return resolve(
                request,
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_SUCCESS_REDIRECT_URI_COOKIE,
                DEFAULT_SUCCESS_REDIRECT_URI);
    }

    public String resolveFailureRedirectUrl(HttpServletRequest request) {
        return resolve(
                request,
                HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_FAILURE_REDIRECT_URI_COOKIE,
                DEFAULT_FAILURE_REDIRECT_URI);
    }

    private String resolve(HttpServletRequest request, String redirectUriCookieName, String fallbackRedirectUri) {
        String origin = getOriginCookie(request);
        String redirectUri = cookieHelper.getCookie(request, redirectUriCookieName);
        logger.info(
                "resolve: originCookie={}, allowedOriginPatterns={}, redirectUriCookieName={}, redirectUriPresent={}",
                origin,
                allowedOriginPatterns,
                redirectUriCookieName,
                redirectUri != null && !UnicodeWhitespace.isBlank(redirectUri));

        String validOrigin = resolveValidOrigin(origin);
        String resolvedRedirectUrl = resolveRedirectUrl(redirectUri, validOrigin);
        String redirectUrl =
                resolvedRedirectUrl != null ? resolvedRedirectUrl : buildRedirectUrl(validOrigin, fallbackRedirectUri);

        logger.info("resolve: redirectUrl={}", redirectUrl);
        return redirectUrl;
    }

    private String getOriginCookie(HttpServletRequest request) {
        String originCookie =
                cookieHelper.getCookie(request, HttpCookieOAuth2AuthorizationRequestRepository.OAUTH2_ORIGIN_COOKIE);
        if (originCookie == null) {
            return null;
        }
        return trimTrailingSlashes(UnicodeWhitespace.trim(originCookie));
    }

    private String resolveValidOrigin(String origin) {
        if (origin != null && corsConfiguration.checkOrigin(origin) != null) {
            return origin;
        }

        logger.warn(
                "resolve: origin not in allowedOriginPatterns, falling back. origin={}, allowedOriginPatterns={}",
                origin,
                allowedOriginPatterns);
        return resolveFallbackOrigin();
    }

    private String resolveFallbackOrigin() {
        for (String pattern : allowedOriginPatterns) {
            try {
                String normalizedPattern = trimTrailingSlashes(pattern);
                String patternOrigin = toOrigin(new URI(normalizedPattern));
                if (patternOrigin != null && patternOrigin.equals(normalizedPattern)) {
                    return patternOrigin;
                }
            } catch (Throwable throwable) {
                continue;
            }
        }
        return DEFAULT_ORIGIN;
    }

    private String resolveRedirectUrl(String redirectUri, String validOrigin) {
        if (redirectUri == null) {
            return null;
        }
        String targetUri = UnicodeWhitespace.trim(redirectUri);
        if (targetUri.isEmpty()) {
            return null;
        }
        if (isInternalPath(targetUri)) {
            return buildRedirectUrl(validOrigin, targetUri);
        }

        return resolveAllowedAbsoluteUrl(targetUri);
    }

    private boolean isInternalPath(String redirectUri) {
        return redirectUri.startsWith("/") && !redirectUri.startsWith("//");
    }

    private String buildRedirectUrl(String origin, String path) {
        return trimTrailingSlashes(origin) + path;
    }

    private String resolveAllowedAbsoluteUrl(String redirectUri) {
        try {
            URI uri = new URI(redirectUri);
            String origin = toOrigin(uri);
            if (origin != null && corsConfiguration.checkOrigin(origin) != null) {
                return redirectUri;
            } else {
                logger.warn(
                        "resolve: redirectUri origin not allowed. redirectOrigin={}, allowedOriginPatterns={}",
                        origin,
                        allowedOriginPatterns);
                return null;
            }
        } catch (Exception e) {
            logger.warn("resolve: invalid redirectUri={}", redirectUri);
            return null;
        }
    }

    private String toOrigin(URI uri) {
        String scheme = uri.getScheme();
        if (scheme == null) {
            return null;
        }
        String host = uri.getHost();
        if (host == null) {
            return null;
        }
        String port = uri.getPort() != -1 ? ":" + uri.getPort() : "";
        return trimTrailingSlashes(scheme + "://" + host + port);
    }

    private static String trimTrailingSlashes(String text) {
        int endIndex = text.length();
        while (endIndex > 0 && text.charAt(endIndex - 1) == '/') {
            endIndex--;
        }
        return text.substring(0, endIndex);
    }
}
