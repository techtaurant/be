package com.techtaurant.mainserver.agent.mcp

import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.post.application.PostDetailReadService
import com.techtaurant.mainserver.post.application.PostLineReadService
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class ReadPostTool(
    private val postDetailReadService: PostDetailReadService,
    private val postLineReadService: PostLineReadService,
    private val urls: ClientPageUrlBuilder,
) : AgentTool {
    override val name = "read_post"
    override val description = "공개 글을 줄 번호와 줄 댓글용 ID로 읽는다. nextLineNumber가 있으면 startLineNumber로 넘겨 이어 읽는다."
    override val requiredScope = AgentTokenScope.READ
    override val inputSchema =
        mapOf(
            "type" to "object",
            "properties" to
                mapOf(
                    "postId" to mapOf("type" to "string", "description" to "글의 UUID"),
                    "startLineNumber" to mapOf("type" to "integer", "minimum" to 1, "default" to 1, "description" to "읽기 시작할 줄 번호"),
                ),
            "required" to listOf("postId"),
        )

    override fun execute(
        token: AuthenticatedAgentToken,
        arguments: Map<String, Any?>,
    ): Any {
        val postId = parsePostId(arguments["postId"] as String)
        val post = postDetailReadService.getAccessiblePostDetailById(postId, userId = null)
        val source = post.content.lines()
        val startLineNumber = (arguments["startLineNumber"] as? Number)?.toDouble()?.toInt() ?: 1
        val start = (startLineNumber - 1).coerceAtMost(source.size)
        val end = pageEndExclusive(source, start)
        // 같은 내용의 줄에 붙는 순번과 코드 블록의 시작을 알기 위해 앞 페이지도 포함한다.
        val ids = if (start == end) emptyMap() else postLineReadService.getLineIdsByNumber(source.subList(0, end))
        val lines =
            (start until end).map { index ->
                val number = index + 1
                mapOf("lineNumber" to number, "id" to ids[number], "text" to source[index])
            }
        return mapOf(
            "postId" to postId,
            "title" to post.title,
            "subtitle" to post.subtitle,
            "authorName" to post.author.name,
            "rooms" to post.tags.map { mapOf("id" to it.id, "name" to it.name) },
            "url" to urls.post(postId),
            "lines" to lines,
            "nextLineNumber" to if (end < source.size) end + 1 else null,
        )
    }

    private fun pageEndExclusive(
        lines: List<String>,
        start: Int,
    ): Int {
        var remaining = PAGE_CHARACTER_LIMIT
        for (index in start until lines.size) {
            val line = lines[index]
            val length = line.codePointCount(0, line.length)
            if (length > remaining) return if (index == start) index + 1 else index
            remaining -= length
        }
        return lines.size
    }

    private fun parsePostId(value: String): UUID {
        val id =
            try {
                UUID.fromString(value)
            } catch (_: IllegalArgumentException) {
                throw ApiException(DefaultStatus.BAD_REQUEST)
            }
        if (!id.toString().equals(value, ignoreCase = true)) throw ApiException(DefaultStatus.BAD_REQUEST)
        return id
    }

    private companion object {
        const val PAGE_CHARACTER_LIMIT = 10_000
    }
}
