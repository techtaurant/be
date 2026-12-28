package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
@Transactional(readOnly = true)
class MessageReplyAuthorReadService(
    private val messageRepository: MessageRepository,
    private val userSummaryReadService: UserSummaryReadService,
) {
    /** 맨 위 메시지마다 답글을 단 사람을 처음 단 순서로 준다. 보이는 답글이 없는 메시지는 결과에 없다. */
    fun getReplyAuthors(
        rootMessageIds: Collection<UUID>,
        viewerId: UUID?,
    ): Map<UUID, List<UserSummaryResponse>> {
        val authorIdsByRootId = messageRepository.findFirstReplyAuthorIds(rootMessageIds, viewerId, MAX_REPLY_AUTHORS)
        val authorById = userSummaryReadService.getUserSummaries(authorIdsByRootId.values.flatten())
        return authorIdsByRootId.mapValues { (_, authorIds) -> authorIds.map { authorById.getValue(it) } }
    }

    companion object {
        private const val MAX_REPLY_AUTHORS = 3
    }
}
