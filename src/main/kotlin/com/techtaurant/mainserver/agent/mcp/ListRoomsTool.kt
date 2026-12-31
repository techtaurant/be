package com.techtaurant.mainserver.agent.mcp

import com.techtaurant.mainserver.agent.application.AgentTokenPermissionPolicy
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.room.application.RoomReadService
import com.techtaurant.mainserver.room.infrastructure.out.RoomTimelineRepository
import org.springframework.stereotype.Component

@Component
class ListRoomsTool(
    private val roomReadService: RoomReadService,
    private val roomTimelineRepository: RoomTimelineRepository,
    private val urls: ClientPageUrlBuilder,
) : AgentTool {
    override val name = "list_rooms"
    override val description = "공개 방을 이름으로 검색하고 방마다 최근 메시지 3개와 토큰의 방 쓰기 허용 여부를 보여 준다."
    override val requiredScope = AgentTokenScope.READ
    override val inputSchema =
        mapOf(
            "type" to "object",
            "properties" to
                mapOf(
                    "keyword" to mapOf("type" to "string", "description" to "방 이름의 일부"),
                    "cursor" to mapOf("type" to "string", "description" to "앞 결과의 nextCursor"),
                    "size" to mapOf("type" to "integer", "minimum" to 1, "maximum" to 50, "default" to DEFAULT_SIZE),
                ),
        )

    override fun execute(
        token: AuthenticatedAgentToken,
        arguments: Map<String, Any?>,
    ): Any {
        val page =
            roomReadService.getRooms(
                keyword = arguments["keyword"] as String?,
                cursor = arguments["cursor"] as String?,
                size = (arguments["size"] as Number?)?.toInt() ?: DEFAULT_SIZE,
            )
        val recent = roomTimelineRepository.findRecentPublicMessages(page.content.map { it.id }, limitPerRoom = 3)
        val rooms =
            page.content.map { room ->
                val messages =
                    recent[room.id].orEmpty().map { message ->
                        mapOf(
                            "id" to message.id,
                            "kind" to message.kind,
                            "authorName" to message.authorName,
                            "summary" to message.summary,
                            "createdAt" to message.createdAt,
                            "url" to urls.message(room.id, message.id),
                        )
                    }
                mapOf(
                    "id" to room.id,
                    "name" to room.name,
                    "description" to room.description,
                    "memberCount" to room.memberCount,
                    "isWritable" to AgentTokenPermissionPolicy.isRoomAllowed(token, room.id),
                    "url" to urls.room(room.id),
                    "recentMessages" to messages,
                )
            }
        return mapOf("rooms" to rooms, "nextCursor" to page.nextCursor)
    }

    private companion object {
        const val DEFAULT_SIZE = 20
    }
}
