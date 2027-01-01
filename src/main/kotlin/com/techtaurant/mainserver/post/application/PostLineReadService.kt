package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.post.dto.PostLineResponse
import com.techtaurant.mainserver.post.dto.PostLinesResponse
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class PostLineReadService(
    private val postDetailReadService: PostDetailReadService,
    private val postLineExtractor: PostLineExtractor,
) {
    fun getLineIdsByNumber(lines: List<String>): Map<Int, String> = postLineExtractor.extract(lines).associate { it.lineNumber to it.id }

    @Transactional(readOnly = true)
    fun getPostLines(
        postId: UUID,
        userId: UUID?,
    ): PostLinesResponse {
        val post = postDetailReadService.getAccessiblePostDetailById(postId, userId)
        val postLines = postLineExtractor.extract(post.content)

        return PostLinesResponse(
            postUpdatedAt = post.updatedAt,
            lines = postLines.map { PostLineResponse.from(it) },
        )
    }
}
