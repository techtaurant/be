package com.techtaurant.mainserver.security.config;

import com.techtaurant.mainserver.security.SecurityConstants;
import com.techtaurant.mainserver.security.handler.CustomAccessDeniedHandler;
import com.techtaurant.mainserver.security.handler.CustomAuthenticationEntryPoint;
import com.techtaurant.mainserver.security.jwt.JwtAuthenticationFilter;
import com.techtaurant.mainserver.security.oauth.handler.OAuth2FailureHandler;
import com.techtaurant.mainserver.security.oauth.handler.OAuth2SuccessHandler;
import com.techtaurant.mainserver.security.oauth.repository.HttpCookieOAuth2AuthorizationRequestRepository;
import com.techtaurant.mainserver.security.oauth.service.CustomOAuth2UserService;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final CustomOAuth2UserService customOAuth2UserService;
    private final OAuth2SuccessHandler oAuth2SuccessHandler;
    private final OAuth2FailureHandler oAuth2FailureHandler;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final TransactionIdMdcFilter transactionIdMdcFilter;
    private final CustomAuthenticationEntryPoint customAuthenticationEntryPoint;
    private final CustomAccessDeniedHandler customAccessDeniedHandler;
    private final CorsProperties corsProperties;
    private final HttpCookieOAuth2AuthorizationRequestRepository cookieOAuth2AuthorizationRequestRepository;

    @Bean
    @SneakyThrows(Exception.class)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        return http.cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(formLogin -> formLogin.disable())
                .httpBasic(httpBasic -> httpBasic.disable())
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(customAuthenticationEntryPoint)
                        .accessDeniedHandler(customAccessDeniedHandler))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(
                                "/",
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/oauth2/**",
                                "/login/**",
                                "/static/images/**")
                        .permitAll()
                        .requestMatchers(SecurityConstants.OPEN_API_PREFIX + "/**")
                        .permitAll()
                        .requestMatchers(SecurityConstants.ADMIN_API_PREFIX + "/**")
                        .hasAuthority(UserRole.ADMIN.getKey())
                        .requestMatchers(SecurityConstants.API_PREFIX + "/**")
                        .hasAnyAuthority(UserRole.ADMIN.getKey(), UserRole.USER.getKey(), UserRole.COMPANY.getKey())
                        .anyRequest()
                        .authenticated())
                // redirectionEndpoint를 재정의하면 CookieHelper.OAUTH2_COOKIE_PATH가 함께 옮겨져야 한다.
                // 두 값이 어긋나면 브라우저가 콜백에 oauth2_ 쿠키를 싣지 않아 모든 로그인이
                // authorization_request_not_found로 실패한다.
                .oauth2Login(oauth2 -> oauth2.authorizationEndpoint(endpoint ->
                                endpoint.authorizationRequestRepository(cookieOAuth2AuthorizationRequestRepository))
                        .userInfoEndpoint(userInfo -> userInfo.userService(customOAuth2UserService))
                        .successHandler(oAuth2SuccessHandler)
                        .failureHandler(oAuth2FailureHandler))
                .addFilterBefore(transactionIdMdcFilter, BasicAuthenticationFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = corsProperties.createCorsConfiguration();
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource configurationSource = new UrlBasedCorsConfigurationSource();
        configurationSource.registerCorsConfiguration("/**", configuration);
        return configurationSource;
    }
}
