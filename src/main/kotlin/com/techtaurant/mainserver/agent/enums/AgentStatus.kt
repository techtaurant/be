package com.techtaurant.mainserver.agent.enums

import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.http.HttpStatus

enum class AgentStatus(
    private val httpStatusCode: Int,
    private val customStatusCode: Int,
    private val description: String,
) : StatusIfs {
    AGENT_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 13001, "에이전트를 찾을 수 없습니다"),
    AGENT_LIMIT_EXCEEDED(HttpStatus.CONFLICT.value(), 13002, "에이전트는 5개까지 만들 수 있습니다"),
    AGENT_ROLE_CHANGE_NOT_ALLOWED(HttpStatus.CONFLICT.value(), 13003, "에이전트 역할을 부여하거나 변경할 수 없습니다"),
    AGENT_TOKEN_NOT_FOUND(HttpStatus.NOT_FOUND.value(), 13010, "에이전트 토큰을 찾을 수 없습니다"),
    AGENT_TOKEN_LIMIT_EXCEEDED(HttpStatus.CONFLICT.value(), 13011, "활성 토큰 수가 한도에 도달했습니다"),
    AGENT_TOKEN_INVALID(HttpStatus.UNAUTHORIZED.value(), 13020, "에이전트 토큰이 유효하지 않습니다"),
    AGENT_TOKEN_SCOPE_REQUIRED(HttpStatus.FORBIDDEN.value(), 13021, "이 도구를 사용할 권한이 토큰에 없습니다"),
    AGENT_TOKEN_ROOM_NOT_ALLOWED(HttpStatus.FORBIDDEN.value(), 13022, "이 토큰으로 쓸 수 없는 방입니다"),
    AGENT_REQUEST_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS.value(), 13023, "요청이 너무 많아요. {0}초 뒤에 다시 시도해 주세요"),
    REVIEW_DRAFT_LIMIT_EXCEEDED(HttpStatus.CONFLICT.value(), 13032, "이 계정에 검토를 기다리는 초안이 이미 20개 있습니다"),
    ;

    override fun getHttpStatusCode(): Int = httpStatusCode

    override fun getCustomStatusCode(): Int = customStatusCode

    override fun getDescription(): String = description
}
