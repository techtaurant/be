package com.techtaurant.mainserver.message.application

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@DisplayName("답글을 대화 순서로 펴기 테스트")
class MessageReplyTreeTest {
    private val rootMessageId = idOf(0)

    @Test
    @DisplayName("부모 바로 뒤에 그 아래 답글이 오고, 부모가 같으면 오래된 것이, 시각도 같으면 id가 작은 것이 앞이다")
    fun flattenBelow_shuffledReplies_ordersByParentThenTime() {
        // Given
        val oldest = replyOf(5, minute = 0)
        val oldestChild = replyOf(2, minute = 20, parent = oldest)
        val oldestGrandchild = replyOf(6, minute = 60, parent = oldestChild)
        val laterChild = replyOf(1, minute = 40, parent = oldest)
        val sameTimeSmallerId = replyOf(3, minute = 10)
        val sameTimeLargerId = replyOf(4, minute = 10)
        val replies = listOf(sameTimeLargerId, oldestGrandchild, laterChild, sameTimeSmallerId, oldestChild, oldest)

        // When & Then
        listOf(replies, replies.reversed()).map { MessageReplyTree(it) }.forEach { tree ->
            assertThat(tree.flattenBelow(rootMessageId).map { it.id })
                .containsExactly(oldest.id, oldestChild.id, oldestGrandchild.id, laterChild.id, sameTimeSmallerId.id, sameTimeLargerId.id)
            assertThat(tree.flattenBelow(oldest.id).map { it.id })
                .containsExactly(oldestChild.id, oldestGrandchild.id, laterChild.id)
        }
    }

    @Test
    @DisplayName("답글에 답글이 10만 단 이어져도 끝까지 편다")
    fun flattenBelow_veryDeepReplies_returnsAll() {
        // Given
        val replies = (2L..100_000L).runningFold(replyOf(1, minute = 0)) { parent, order -> replyOf(order, minute = 0, parent) }

        // When & Then
        assertThat(MessageReplyTree(replies).flattenBelow(rootMessageId).map { it.id }).isEqualTo(replies.map { it.id })
    }

    private fun replyOf(
        order: Long,
        minute: Long,
        parent: MessageReplyNode? = null,
    ) = MessageReplyNode(idOf(order), parent?.id ?: rootMessageId, createdAt = Instant.EPOCH.plusSeconds(minute * 60))

    private fun idOf(order: Long) = UUID(0, order)
}
