package com.techtaurant.mainserver.message

import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.user.entity.User
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

// 답글과 지운 메시지는 아직 만드는 API가 없어 행을 직접 넣는다. 부모를 정하면 답글이 된다.
fun JdbcTemplate.insertTestMessage(
    author: User,
    parentMessageId: UUID? = null,
    rootMessageId: UUID? = parentMessageId,
    deletedAt: Instant? = null,
): UUID {
    val messageId = UUID.randomUUID()
    update(
        """
        INSERT INTO messages (
            id, kind, author_id, parent_message_id, root_message_id,
            content, search_text, deleted_at_utc, created_at_utc, updated_at_utc
        )
        VALUES (?, ?::message_kind, ?, ?, ?, '본문', '본문', ?, now(), now())
        """.trimIndent(),
        messageId,
        if (parentMessageId == null) "MESSAGE" else "REPLY",
        author.id,
        parentMessageId,
        rootMessageId,
        deletedAt?.atOffset(ZoneOffset.UTC),
    )
    return messageId
}

// 방에 올라온 시각을 정해 넣는다. 글을 정하면 그 글의 줄 댓글이 된다.
fun MessageRepository.saveTestRoomMessage(
    rooms: List<Tag>,
    author: User,
    createdAt: Instant,
    postId: UUID? = null,
    deletedAt: Instant? = null,
): UUID {
    val message =
        Message(
            kind = if (postId == null) MessageKind.MESSAGE else MessageKind.LINE,
            authorId = requireNotNull(author.id),
            content = "본문",
            postId = postId,
            deletedAt = deletedAt,
            createdAt = createdAt,
        )
    return requireNotNull(saveRootMessage(message, rooms.map { requireNotNull(it.id) }).id)
}
