package com.techtaurant.mainserver.agent.mcp

import com.fasterxml.jackson.databind.ObjectMapper
import com.techtaurant.mainserver.agent.application.AgentTokenAuthenticationService
import com.techtaurant.mainserver.common.status.StatusMessageResolver
import com.techtaurant.mainserver.security.config.TransactionIdMdcFilter
import com.techtaurant.mainserver.security.jwt.JwtAuthenticationFilter
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.annotation.Order
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher

@Configuration
class McpSecurityConfig {
    @Bean
    fun jwtFilterRegistration(filter: JwtAuthenticationFilter) = FilterRegistrationBean(filter).apply { isEnabled = false }

    @Bean
    @Order(1)
    fun mcpSecurityFilterChain(
        http: HttpSecurity,
        transactionIdMdcFilter: TransactionIdMdcFilter,
        service: AgentTokenAuthenticationService,
        jwtTokenProvider: JwtTokenProvider,
        messages: StatusMessageResolver,
        objectMapper: ObjectMapper,
    ): SecurityFilterChain {
        val filter = AgentTokenAuthenticationFilter(service, jwtTokenProvider, messages, objectMapper)
        return http
            .securityMatcher(PathPatternRequestMatcher.withDefaults().matcher("/mcp"))
            .csrf { it.disable() }
            .cors { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { it.anyRequest().authenticated() }
            .addFilterBefore(filter, BasicAuthenticationFilter::class.java)
            .addFilterBefore(transactionIdMdcFilter, AgentTokenAuthenticationFilter::class.java)
            .build()
    }
}
