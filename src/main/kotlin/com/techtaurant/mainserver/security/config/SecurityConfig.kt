package com.techtaurant.mainserver.security.config

import com.techtaurant.mainserver.security.SecurityConstants
import com.techtaurant.mainserver.security.handler.CustomAccessDeniedHandler
import com.techtaurant.mainserver.security.handler.CustomAuthenticationEntryPoint
import com.techtaurant.mainserver.security.jwt.JwtAuthenticationFilter
import com.techtaurant.mainserver.security.oauth.handler.OAuth2FailureHandler
import com.techtaurant.mainserver.security.oauth.handler.OAuth2SuccessHandler
import com.techtaurant.mainserver.security.oauth.repository.HttpCookieOAuth2AuthorizationRequestRepository
import com.techtaurant.mainserver.security.oauth.service.CustomOAuth2UserService
import com.techtaurant.mainserver.user.enums.UserRole
import jakarta.servlet.DispatcherType
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

@Configuration
@EnableWebSecurity
class SecurityConfig(
    private val customOAuth2UserService: CustomOAuth2UserService,
    private val oAuth2SuccessHandler: OAuth2SuccessHandler,
    private val oAuth2FailureHandler: OAuth2FailureHandler,
    private val jwtAuthenticationFilter: JwtAuthenticationFilter,
    private val transactionIdMdcFilter: TransactionIdMdcFilter,
    private val customAuthenticationEntryPoint: CustomAuthenticationEntryPoint,
    private val customAccessDeniedHandler: CustomAccessDeniedHandler,
    private val corsProperties: CorsProperties,
    private val cookieOAuth2AuthorizationRequestRepository: HttpCookieOAuth2AuthorizationRequestRepository,
) {
    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        return http
            .cors { it.configurationSource(corsConfigurationSource()) }
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .formLogin { it.disable() }
            .httpBasic { it.disable() }
            .exceptionHandling { exception ->
                exception
                    .authenticationEntryPoint(customAuthenticationEntryPoint)
                    .accessDeniedHandler(customAccessDeniedHandler)
            }
            .authorizeHttpRequests { authorize ->
                authorize
                    // 비동기 응답이 끝날 때의 재처리에는 인증 필터가 돌지 않는다. 처음 요청의 권한 검사는 그대로다.
                    .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()
                    .requestMatchers(
                        "/",
                        "/swagger-ui/**",
                        "/v3/api-docs/**",
                        "/oauth2/**",
                        "/login/**",
                        "/static/images/**",
                    ).permitAll()
                    .requestMatchers(
                        "${SecurityConstants.OPEN_API_PREFIX}/**",
                    ).permitAll()
                    .requestMatchers(
                        "${SecurityConstants.ADMIN_API_PREFIX}/**",
                    ).hasAuthority(UserRole.ADMIN.key)
                    .requestMatchers(
                        "${SecurityConstants.API_PREFIX}/**",
                    ).hasAnyAuthority(
                        UserRole.ADMIN.key,
                        UserRole.USER.key,
                        UserRole.COMPANY.key,
                    )
                    .anyRequest().authenticated()
            }
            // redirectionEndpoint를 재정의하면 CookieHelper.OAUTH2_COOKIE_PATH가 함께 옮겨져야 한다.
            // 두 값이 어긋나면 브라우저가 콜백에 oauth2_ 쿠키를 싣지 않아 모든 로그인이
            // authorization_request_not_found로 실패한다.
            .oauth2Login { oauth2 ->
                oauth2
                    .authorizationEndpoint { endpoint ->
                        endpoint.authorizationRequestRepository(cookieOAuth2AuthorizationRequestRepository)
                    }
                    .userInfoEndpoint { it.userService(customOAuth2UserService) }
                    .successHandler(oAuth2SuccessHandler)
                    .failureHandler(oAuth2FailureHandler)
            }
            .addFilterBefore(transactionIdMdcFilter, BasicAuthenticationFilter::class.java)
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter::class.java)
            .build()
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val configuration =
            corsProperties.createCorsConfiguration().apply {
                allowedMethods = listOf("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                allowedHeaders = listOf("*")
                allowCredentials = true
                maxAge = 3600L
            }

        return UrlBasedCorsConfigurationSource().apply {
            registerCorsConfiguration("/**", configuration)
        }
    }
}
