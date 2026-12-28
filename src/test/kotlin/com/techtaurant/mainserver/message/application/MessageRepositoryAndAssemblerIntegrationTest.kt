package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.dto.MessageRoomResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.assertj.core.api.Assertions.tuple
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@DisplayName("메시지 저장소와 응답 조립 통합 테스트")
class MessageRepositoryAndAssemblerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var messageResponseAssembler: MessageResponseAssembler

    @Autowired
    private lateinit var userSummaryReadService: UserSummaryReadService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private lateinit var authorId: UUID

    @BeforeEach
    fun saveAuthor() {
        authorId = userRepository.saveTestUser().id!!
    }

    @Test
    @DisplayName("방 3개를 골라 저장하면 고른 순서대로 오고, 방 없이 저장하면 빈 배열이 온다")
    fun saveRootMessage_threeRoomsOrNoRoom_keepsChosenOrder() {
        // Given
        val (firstSavedRoom, secondSavedRoom, thirdSavedRoom) = listOf("Kotlin", "Linux", "PostgreSQL").map { saveRoom(it) }
        val chosenRooms = listOf(thirdSavedRoom, firstSavedRoom, secondSavedRoom)

        // When
        val messageWithRooms = messageRepository.saveRootMessage(rootMessage(), chosenRooms.map { it.id })
        val messageWithoutRoom = messageRepository.saveRootMessage(rootMessage(), emptyList())

        // Then
        val responses = messageResponseAssembler.assemble(listOf(messageWithRooms, messageWithoutRoom), viewerId = null)
        assertThat(responses.map { it.rooms }).containsExactly(chosenRooms, emptyList())
    }

    @Test
    @DisplayName("이어 쓴 문단은 그대로 저장되고 검색용 글자는 본문과 이어 쓴 문단이며, 빈 글자로 정하면 빈 글자다")
    fun saveRootMessage_continuedContentsAndSearchText_savesGivenValues() {
        // When
        val message = saveAndFindMessage(rootMessage(content = "첫 문단", continuedContents = listOf("둘째 문단", "셋째 문단")))
        val messageWithEmptySearchText =
            saveAndFindMessage(Message(kind = MessageKind.MESSAGE, authorId = authorId, content = "본문", searchText = ""))

        // Then
        assertThat(message?.continuedContents).containsExactly("둘째 문단", "셋째 문단")
        assertThat(message?.searchText).contains("첫 문단", "둘째 문단", "셋째 문단")
        assertThat(messageWithEmptySearchText?.searchText).isEqualTo("")
    }

    @Test
    @DisplayName("시각과 조회 수를 정해 저장하면 메시지와 방 연결의 시각이 모두 그 시각이고 조회 수도 그대로다")
    fun saveRootMessage_givenCreatedAtAndViewCount_savesGivenValues() {
        // Given
        val lastMonth = Instant.parse("2026-11-15T03:04:05Z")
        val message =
            Message(kind = MessageKind.MESSAGE, authorId = authorId, content = "본문", viewCount = 7, createdAt = lastMonth)

        // When
        val foundMessage = saveAndFindMessage(message, listOf(saveRoom("Kotlin").id))

        // Then
        val roomCreatedAts = jdbcTemplate.queryForList("SELECT created_at_utc FROM message_rooms", OffsetDateTime::class.java)
        assertThat(foundMessage?.createdAt).isEqualTo(lastMonth)
        assertThat(foundMessage?.viewCount).isEqualTo(7)
        assertThat(roomCreatedAts.map { it.toInstant() }).containsExactly(lastMonth)
    }

    @Test
    @DisplayName("바깥 트랜잭션 없이 같은 방을 두 번 넘겨 저장하면 실패하고 메시지도 방 연결도 남지 않는다")
    fun saveRootMessage_duplicatedRoomWithoutOuterTransaction_savesNothing() {
        // Given
        val roomId = saveRoom("Kotlin").id

        // When
        assertThatThrownBy { messageRepository.saveRootMessage(rootMessage(), listOf(roomId, roomId)) }
            .isInstanceOf(DuplicateKeyException::class.java)
            .hasMessageContaining("message_rooms_pkey")

        // Then
        assertThat(jdbcTemplate.queryForList("SELECT id FROM messages", UUID::class.java)).isEmpty()
        assertThat(jdbcTemplate.queryForList("SELECT message_id FROM message_rooms", UUID::class.java)).isEmpty()
    }

    @Test
    @DisplayName("여러 건을 읽으면 지운 메시지도 오고 없는 id만 빠진다")
    fun findByIds_deletedAndUnknownIds_omitsOnlyUnknownId() {
        // Given
        val deletedAt = Instant.parse("2026-12-01T00:00:00Z")
        val messageId = insertMessage(MessageKind.MESSAGE)
        val deletedMessageId = insertMessage(MessageKind.MESSAGE, deletedAt = deletedAt)

        // When
        val messages = messageRepository.findByIds(listOf(messageId, UUID.randomUUID(), deletedMessageId))

        // Then
        assertThat(messages.map { it.id to it.deletedAt })
            .containsExactlyInAnyOrder(messageId to null, deletedMessageId to deletedAt)
    }

    @Test
    @DisplayName("작성자 5명의 메시지 20개를 조립해도 1개일 때와 SQL 수가 같고, 넘긴 순서와 저장한 값이 그대로다")
    fun assemble_moreMessages_executesSameStatementCountInGivenOrder() {
        // Given
        val authorIds = List(5) { userRepository.saveTestUser().id!! }
        val rooms = listOf(saveRoom("Kotlin"), saveRoom("Linux"))
        val messages =
            List(20) { number ->
                val message =
                    Message(
                        kind = MessageKind.MESSAGE,
                        authorId = authorIds[number % authorIds.size],
                        content = "본문 $number",
                        continuedContents = listOf("이어 쓴 문단 $number"),
                        likeCount = 100L + number,
                        replyCount = 200L + number,
                        repostCount = 300L + number,
                    )
                messageRepository.saveRootMessage(message, rooms.map { it.id })
            }.reversed()
        var responses = emptyList<MessageResponse>()

        // When
        val singleMessageStatementCount =
            sqlStatementCounter.countStatements { messageResponseAssembler.assemble(messages.take(1), viewerId = null) }
        val manyMessagesStatementCount =
            sqlStatementCounter.countStatements { responses = messageResponseAssembler.assemble(messages, viewerId = null) }

        // Then
        val authorById = userSummaryReadService.getUserSummaries(authorIds)
        assertThat(responses.map { it.id }).containsExactlyElementsOf(messages.map { it.id })
        assertThat(responses).containsExactlyElementsOf(
            messages.map { message ->
                MessageResponse(
                    id = message.id!!,
                    kind = MessageKind.MESSAGE,
                    author = authorById.getValue(message.authorId),
                    rooms = rooms,
                    content = message.content,
                    continuedContents = message.continuedContents,
                    likeCount = message.likeCount,
                    replyCount = message.replyCount,
                    repostCount = message.repostCount,
                    parentMessageId = null,
                    rootMessageId = null,
                    createdAt = message.createdAt,
                )
            },
        )
        assertThat(manyMessagesStatementCount).isEqualTo(singleMessageStatementCount)
    }

    @Test
    @DisplayName("답글과 답글의 답글을 조립하면 방은 맨 위 메시지의 방이다")
    fun assemble_replies_returnsRoomsOfRootMessage() {
        // Given
        val rooms = listOf(saveRoom("Kotlin"), saveRoom("Linux")).reversed()
        val rootMessageId = insertMessage(MessageKind.MESSAGE)
        rooms.forEachIndexed { position, room ->
            jdbcTemplate.update(
                "INSERT INTO message_rooms (message_id, tag_id, position, created_at_utc) VALUES (?, ?, ?, now())",
                rootMessageId,
                room.id,
                position,
            )
        }
        val replyId = insertMessage(MessageKind.REPLY, parentMessageId = rootMessageId, rootMessageId = rootMessageId)
        val nestedReplyId = insertMessage(MessageKind.REPLY, parentMessageId = replyId, rootMessageId = rootMessageId)

        // When
        val replies = messageRepository.findByIds(listOf(replyId, nestedReplyId))
        val responses = messageResponseAssembler.assemble(replies, viewerId = null)

        // Then
        assertThat(responses)
            .extracting({ it.id }, { it.parentMessageId }, { it.rootMessageId }, { it.rooms })
            .containsExactlyInAnyOrder(
                tuple(replyId, rootMessageId, rootMessageId, rooms),
                tuple(nestedReplyId, replyId, rootMessageId, rooms),
            )
    }

    private fun rootMessage(
        content: String = "본문",
        continuedContents: List<String> = emptyList(),
    ): Message = Message(kind = MessageKind.MESSAGE, authorId = authorId, content = content, continuedContents = continuedContents)

    private fun saveAndFindMessage(
        message: Message,
        tagIds: List<UUID> = emptyList(),
    ): Message? = messageRepository.saveRootMessage(message, tagIds).id?.let { messageRepository.findById(it) }

    private fun saveRoom(name: String): MessageRoomResponse {
        val tag = tagRepository.save(Tag(name = name))
        return MessageRoomResponse(id = tag.id!!, name = tag.name)
    }

    private fun insertMessage(
        kind: MessageKind,
        parentMessageId: UUID? = null,
        rootMessageId: UUID? = null,
        deletedAt: Instant? = null,
    ): UUID {
        val messageId = UUID.randomUUID()
        jdbcTemplate.update(
            """
            INSERT INTO messages (
                id, kind, author_id, parent_message_id, root_message_id,
                content, search_text, deleted_at_utc, created_at_utc, updated_at_utc
            )
            VALUES (?, ?::message_kind, ?, ?, ?, '본문', '본문', ?, now(), now())
            """.trimIndent(),
            messageId,
            kind.name,
            authorId,
            parentMessageId,
            rootMessageId,
            deletedAt?.atOffset(ZoneOffset.UTC),
        )
        return messageId
    }
}
