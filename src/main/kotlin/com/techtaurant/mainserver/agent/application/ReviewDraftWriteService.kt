package com.techtaurant.mainserver.agent.application

import com.techtaurant.mainserver.agent.entity.ReviewDraft
import com.techtaurant.mainserver.agent.enums.AgentStatus
import com.techtaurant.mainserver.agent.infrastructure.out.ReviewDraftRepository
import com.techtaurant.mainserver.agent.mcp.AuthenticatedAgentToken
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.post.application.PostPublishValidator
import com.techtaurant.mainserver.post.entity.TaggedContent
import com.techtaurant.mainserver.post.entity.normalizeTagName
import com.techtaurant.mainserver.post.entity.validateTagNameLength
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class ReviewDraftWriteService(
    private val reviewDraftRepository: ReviewDraftRepository,
    private val tagRepository: TagRepository,
    private val userRepository: UserRepository,
) {
    @Transactional
    fun createDraft(
        token: AuthenticatedAgentToken,
        title: String,
        content: String,
        tags: List<String>,
        subtitle: String? = null,
        categoryPath: String? = null,
    ): UUID {
        PostPublishValidator.validateTitleAndContent(title, content)
        val segments = PostPublishValidator.validateCategoryDepth(categoryPath.orEmpty())
        if (title.exceeds(ReviewDraft.MAX_TITLE_LENGTH) ||
            subtitle.orEmpty().exceeds(ReviewDraft.MAX_TITLE_LENGTH) ||
            content.exceeds(ReviewDraft.MAX_CONTENT_LENGTH) ||
            categoryPath.orEmpty().exceeds(ReviewDraft.MAX_CATEGORY_PATH_LENGTH) ||
            segments.any { it.exceeds(ReviewDraft.MAX_CATEGORY_NAME_LENGTH) }
        ) {
            throw ApiException(DefaultStatus.BAD_REQUEST)
        }

        val names = tags.map(::normalizeTagName).filter(String::isNotEmpty).distinctBy(String::lowercase)
        if (names.isEmpty()) throw ApiException(DefaultStatus.BAD_REQUEST)
        TaggedContent.validateTagNameCount(names)
        names.forEach(::validateTagNameLength)
        validateRooms(token, names)

        val author = userRepository.findById(token.accountUserId).orElseThrow { ApiException(UserStatus.USER_NOT_FOUND) }
        val authorId = requireNotNull(author.id)
        if (reviewDraftRepository.countPendingByAuthorUserId(authorId) >= MAX_PENDING_DRAFTS) {
            throw ApiException(AgentStatus.REVIEW_DRAFT_LIMIT_EXCEEDED)
        }
        return reviewDraftRepository.save(
            ReviewDraft(
                authorUserId = authorId,
                agentTokenId = token.tokenId,
                title = title,
                content = content,
                tags = names,
                subtitle = subtitle,
                categoryPath = categoryPath,
            ),
        )
    }

    private fun validateRooms(
        token: AuthenticatedAgentToken,
        names: List<String>,
    ) {
        if (token.allowedRoomIds == null) return
        val roomsByName =
            tagRepository.findByNameIgnoreCaseIn(names)
                .distinctBy { it.name.lowercase() }
                .associateBy { it.name.lowercase() }
        val roomIds = names.map { roomsByName[it.lowercase()]?.id ?: throw ApiException(AgentStatus.AGENT_TOKEN_ROOM_NOT_ALLOWED) }
        AgentTokenPermissionPolicy.requireAllRoomsAllowed(token, roomIds)
    }

    private fun String.exceeds(limit: Int): Boolean = codePointCount(0, length) > limit

    private companion object {
        const val MAX_PENDING_DRAFTS = 20
    }
}
