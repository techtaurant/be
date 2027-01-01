package com.techtaurant.mainserver.agent.mcp

import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.link.application.LinkReadService
import org.springframework.stereotype.Component

@Component
class FindLinkTool(
    private val linkReadService: LinkReadService,
    private val urls: ClientPageUrlBuilder,
) : AgentTool {
    override val name = "find_link"
    override val description = "주소로 링크의 등록 여부와 정규 주소를 확인하고, 등록된 링크의 제목과 대화 주소를 보여 준다."
    override val requiredScope = AgentTokenScope.READ
    override val inputSchema =
        mapOf(
            "type" to "object",
            "properties" to mapOf("url" to mapOf("type" to "string", "description" to "찾을 링크 주소")),
            "required" to listOf("url"),
        )

    override fun execute(
        token: AuthenticatedAgentToken,
        arguments: Map<String, Any?>,
    ): Any {
        val result = linkReadService.lookupLink(arguments["url"] as String)
        val link =
            result.link?.let {
                mapOf(
                    "id" to it.id,
                    "title" to it.title,
                    "canonicalUrl" to it.canonicalUrl,
                    "conversationUrl" to urls.link(it.id),
                )
            }
        return mapOf("isRegistered" to (link != null), "canonicalUrl" to result.canonicalUrl, "link" to link)
    }
}
