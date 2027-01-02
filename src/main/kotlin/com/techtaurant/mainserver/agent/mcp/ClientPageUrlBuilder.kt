package com.techtaurant.mainserver.agent.mcp

import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class ClientPageUrlBuilder(
    @Value("\${app.client-base-url}") clientBaseUrl: String,
) {
    private val baseUrl = clientBaseUrl.trimEnd('/')

    fun room(roomId: UUID): String = "$baseUrl/rooms/$roomId"

    fun link(linkId: UUID): String = "$baseUrl/links/$linkId"

    fun post(postId: UUID): String = "$baseUrl/posts/$postId"

    fun message(
        roomId: UUID,
        messageId: UUID,
    ): String = "${room(roomId)}?focus=$messageId"
}
