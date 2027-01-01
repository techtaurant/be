package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.link.application.LinkSummaryReadService
import com.techtaurant.mainserver.message.dto.MessagePostSummaryResponse
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.infrastructure.out.MessageLikeLogRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageMentionRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepostRepository
import com.techtaurant.mainserver.user.application.BannedUserMaskingService
import com.techtaurant.mainserver.user.application.UserBanService
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import org.springframework.stereotype.Component
import java.util.UUID

@Component
class MessageResponseAssembler(
    private val messageRepository: MessageRepository,
    private val messageLikeLogRepository: MessageLikeLogRepository,
    private val messageRepostRepository: MessageRepostRepository,
    private val messageMentionRepository: MessageMentionRepository,
    private val mentionedHandleParser: MentionedHandleParser,
    private val userSummaryReadService: UserSummaryReadService,
    private val userBanService: UserBanService,
    private val bannedUserMaskingService: BannedUserMaskingService,
    private val messagePostSummaryReadService: MessagePostSummaryReadService,
    private val linkSummaryReadService: LinkSummaryReadService,
) {
    /** 볼 수 있는 메시지와 글인지는 확인하지 않는다. 그 확인은 메시지를 고르는 쪽이 한다. */
    fun assemble(
        messages: List<Message>,
        viewerId: UUID?,
    ): List<MessageResponse> {
        if (messages.isEmpty()) {
            return emptyList()
        }

        val bannedUserIds = userBanService.getBannedUserIds(viewerId)
        val parentAuthorIdByReplyId = findParentAuthorIds(messages).filterValues { it !in bannedUserIds }
        val userById = userSummaryReadService.getUserSummaries(messages.map { it.authorId } + parentAuthorIdByReplyId.values)
        val roomsByMessageId = messageRepository.findRoomsByMessageIds(messages.map { it.topMessageId() }.distinct())
        val likeStatusByMessageId = findLikeStatuses(messages, viewerId)
        val repostedMessageIds = viewerId?.let { messageRepostRepository.findRepostedMessageIdsIn(messages.map { it.id!! }, it) }.orEmpty()
        val mentionsByMessageId = messageMentionRepository.findByMessageIds(messages.map { it.id!! })
        val linkById = linkSummaryReadService.getLinkSummaries(messages.mapNotNull { it.linkId })
        val postSummaryById =
            messagePostSummaryReadService.getPostSummaries(messages.mapNotNull { it.postId }.distinct())
                .mapValues { (_, postSummary) -> selectVisibleCoauthors(postSummary, bannedUserIds) }

        return messages.map { message ->
            MessageResponse(
                id = message.id!!,
                kind = message.kind,
                author = userById.getValue(message.authorId),
                rooms = roomsByMessageId[message.topMessageId()].orEmpty(),
                content = message.content,
                continuedContents = message.continuedContents,
                mentions = mentionsByMessageId[message.id].orEmpty(),
                likeCount = message.likeCount,
                likeStatus = likeStatusByMessageId[message.id] ?: LikeStatus.NONE,
                replyCount = message.replyCount,
                repostCount = message.repostCount,
                isReposted = message.id in repostedMessageIds,
                parentMessageId = message.parentMessageId,
                rootMessageId = message.rootMessageId,
                parentAuthor = parentAuthorIdByReplyId[message.parentMessageId]?.let { userById.getValue(it) },
                post = message.postId?.let { postSummaryById[it] },
                link = message.linkId?.let { linkById[it] },
                createdAt = message.createdAt,
            )
        }.map { if (it.author.id in bannedUserIds) maskBannedReply(it) else maskBannedMentions(it, bannedUserIds) }
    }

    private fun selectVisibleCoauthors(
        postSummary: MessagePostSummaryResponse,
        bannedUserIds: Set<UUID>,
    ): MessagePostSummaryResponse = postSummary.copy(coauthors = postSummary.coauthors.filterNot { it.id in bannedUserIds })

    // 아이디는 바뀔 수 있어 쓸 때 저장한 언급으로 누구를 가릴지 정한다.
    private fun maskBannedMentions(
        message: MessageResponse,
        bannedUserIds: Set<UUID>,
    ): MessageResponse {
        val (bannedMentions, visibleMentions) = message.mentions.partition { it.userId in bannedUserIds }
        if (bannedMentions.isEmpty()) {
            return message
        }
        val bannedHandles = bannedMentions.map { it.handle }.toSet()
        val maskedMention = bannedUserMaskingService.maskMention()
        return message.copy(
            content = mentionedHandleParser.replaceMentions(message.content, bannedHandles, maskedMention),
            continuedContents = message.continuedContents.map { mentionedHandleParser.replaceMentions(it, bannedHandles, maskedMention) },
            mentions = visibleMentions,
        )
    }

    // 차단한 사람의 맨 위 메시지는 목록과 한 건 조회에서 빠지므로 여기서 가려지는 것은 답글뿐이다.
    private fun maskBannedReply(reply: MessageResponse): MessageResponse {
        val maskedName = bannedUserMaskingService.maskAuthorName(reply.author.id)
        val maskedAuthor =
            UserSummaryResponse(
                id = bannedUserMaskingService.maskAuthorId(reply.author.id),
                name = maskedName,
                handle = maskedName,
                profileImageUrl = null,
                isAgent = reply.author.isAgent,
            )
        return reply.copy(
            author = maskedAuthor,
            content = "",
            continuedContents = emptyList(),
            mentions = emptyList(),
            link = null,
            isBanned = true,
        )
    }

    // 부모가 답글일 때만 부모를 쓴 사람을 준다. 맨 위 메시지와 거기에 바로 단 답글뿐이면 조회하지 않는다.
    private fun findParentAuthorIds(messages: List<Message>): Map<UUID?, UUID> {
        val parentReplyIds = messages.filter { it.parentMessageId != it.rootMessageId }.mapNotNull { it.parentMessageId }
        return messageRepository.findByIds(parentReplyIds.distinct()).associate { it.id to it.authorId }
    }

    private fun findLikeStatuses(
        messages: List<Message>,
        viewerId: UUID?,
    ): Map<UUID, LikeStatus> {
        if (viewerId == null) {
            return emptyMap()
        }
        return messageLikeLogRepository.findByMessageIdInAndUserId(messages.map { it.id!! }, viewerId)
            .associate { it.messageId to if (it.isLiked) LikeStatus.LIKE else LikeStatus.DISLIKE }
    }

    private fun Message.topMessageId(): UUID = rootMessageId ?: id!!
}
