package com.techtaurant.mainserver.agent.mcp

import com.fasterxml.jackson.databind.ObjectMapper
import com.techtaurant.mainserver.agent.application.AgentTokenAuthenticationService
import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.common.dto.ApiResponse
import com.techtaurant.mainserver.common.status.StatusMessageResolver
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import jakarta.servlet.http.HttpServletResponseWrapper
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.web.filter.OncePerRequestFilter

private val bearerToken = Regex("(?i:Bearer) bz_live_[0-9a-f]{32}")

class AgentTokenAuthenticationFilter(
    private val service: AgentTokenAuthenticationService,
    private val jwtTokenProvider: JwtTokenProvider,
    private val messages: StatusMessageResolver,
    private val objectMapper: ObjectMapper,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val header = request.getHeader("Authorization")
        val token =
            if (header != null && bearerToken.matches(header)) {
                service.authenticate(jwtTokenProvider.hashToken(header.substringAfter(' ')))
            } else {
                null
            }
        if (token == null) {
            val status = AgentStatus.AGENT_TOKEN_INVALID
            response.status = status.getHttpStatusCode()
            response.setHeader("WWW-Authenticate", "Bearer")
            response.contentType = "application/json;charset=UTF-8"
            objectMapper.writeValue(response.writer, ApiResponse.error<Any>(status, messages.resolve(status, request)))
            return
        }

        if (request.method != "POST") {
            response.status = HttpServletResponse.SC_METHOD_NOT_ALLOWED
            return
        }

        SecurityContextHolder.getContext().authentication = UsernamePasswordAuthenticationToken.authenticated(token, null, emptyList())
        filterChain.doFilter(request, McpResponse(response))
    }

    // 서블릿의 sendError가 /error로 재진입하면 화면용 인증 체인이 응답을 401로 바꾼다.
    private class McpResponse(response: HttpServletResponse) : HttpServletResponseWrapper(response) {
        override fun sendError(sc: Int) = setStatus(sc)

        override fun sendError(
            sc: Int,
            msg: String?,
        ) = setStatus(sc)
    }
}
