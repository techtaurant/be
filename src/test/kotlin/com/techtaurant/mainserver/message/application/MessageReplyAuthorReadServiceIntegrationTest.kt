package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

@DisplayName("답글 단 사람 조회 통합 테스트")
class MessageReplyAuthorReadServiceIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageReplyAuthorReadService: MessageReplyAuthorReadService

    @Autowired
    private lateinit var userSummaryReadService: UserSummaryReadService

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Test
    @DisplayName("깊이와 상관없이 처음 단 순서로 겹치지 않게 3명이 오고, 차단한 사람은 뺀 3명이 온다")
    fun getReplyAuthors_repeatedAuthor_returnsFirstThreeDistinctAuthors() {
        // Given
        val (first, second, third, fourth) = List(4) { userRepository.saveTestUser() }
        val viewer = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = second))
        val messageId = jdbcTemplate.insertTestMessage(fourth)
        saveReply(messageId, fourth, minute = 40)
        val firstReplyId = saveReply(messageId, first, minute = 0)
        saveReply(messageId, first, minute = 50)
        saveReply(messageId, third, minute = 30)
        saveReply(messageId, second, minute = 10, parentMessageId = firstReplyId)
        saveReply(messageId, first, minute = 20, parentMessageId = firstReplyId)

        // When
        val authors = messageReplyAuthorReadService.getReplyAuthors(listOf(messageId), viewerId = null)
        val authorsForViewer = messageReplyAuthorReadService.getReplyAuthors(listOf(messageId), viewer.id)

        // Then
        assertThat(authors).isEqualTo(mapOf(messageId to summariesOf(first, second, third)))
        assertThat(authorsForViewer).isEqualTo(mapOf(messageId to summariesOf(first, third, fourth)))
    }

    @Test
    @DisplayName("메시지마다 따로 고르며, 지운 답글은 단 적이 없는 것으로 보고, 답글이 없는 메시지는 결과에 없다")
    fun getReplyAuthors_severalMessages_omitsMessagesWithoutReply() {
        // Given
        val (lateAuthor, earlyAuthor) = List(2) { userRepository.saveTestUser() }
        val (messageId, otherMessageId, onlyDeletedReplyMessageId, noReplyMessageId) =
            List(
                4,
            ) { jdbcTemplate.insertTestMessage(earlyAuthor) }
        saveReply(messageId, lateAuthor, minute = 0, deletedAt = Instant.now())
        saveReply(messageId, earlyAuthor, minute = 10)
        saveReply(messageId, lateAuthor, minute = 20)
        saveReply(otherMessageId, lateAuthor, minute = 5)
        saveReply(onlyDeletedReplyMessageId, lateAuthor, minute = 0, deletedAt = Instant.now())
        val messageIds = listOf(messageId, otherMessageId, onlyDeletedReplyMessageId, noReplyMessageId, UUID.randomUUID())

        // When & Then
        assertThat(messageReplyAuthorReadService.getReplyAuthors(messageIds, viewerId = null))
            .isEqualTo(mapOf(messageId to summariesOf(earlyAuthor, lateAuthor), otherMessageId to summariesOf(lateAuthor)))
        assertThat(messageReplyAuthorReadService.getReplyAuthors(emptyList(), viewerId = null)).isEmpty()
    }

    @Test
    @DisplayName("메시지가 1개여도 20개여도 SQL 수가 같다")
    fun getReplyAuthors_moreMessages_keepsStatementCount() {
        // Given
        val viewer = userRepository.saveTestUser()
        val messageIds =
            List(20) {
                val replyAuthor = userRepository.saveTestUser()
                jdbcTemplate.insertTestMessage(replyAuthor).also { messageId -> saveReply(messageId, replyAuthor, minute = 0) }
            }

        // When
        val statementCounts =
            listOf(1, 20).map { messageCount ->
                sqlStatementCounter.countStatements {
                    val authors = messageReplyAuthorReadService.getReplyAuthors(messageIds.take(messageCount), viewer.id)
                    assertThat(authors).hasSize(messageCount)
                }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    private fun summariesOf(vararg users: User) =
        userSummaryReadService.getUserSummaries(users.map { it.id!! }).let { summaryById -> users.map { summaryById.getValue(it.id!!) } }

    private fun saveReply(
        messageId: UUID,
        author: User,
        minute: Long,
        parentMessageId: UUID = messageId,
        deletedAt: Instant? = null,
    ): UUID {
        val reply =
            Message(
                kind = MessageKind.REPLY,
                authorId = author.id!!,
                content = "답글",
                parentMessageId = parentMessageId,
                rootMessageId = messageId,
                deletedAt = deletedAt,
                createdAt = Instant.parse("2026-12-01T10:00:00Z").plusSeconds(minute * 60),
            )
        return messageRepository.saveReply(reply).id!!
    }
}
