package com.techtaurant.mainserver.realtime.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.techtaurant.mainserver.config.REALTIME_AFTER_COMMIT_TASK_EXECUTOR
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.application.MessageReplyWriteService
import com.techtaurant.mainserver.message.application.MessageWriteService
import com.techtaurant.mainserver.message.dto.CreateMessageReplyRequest
import com.techtaurant.mainserver.message.dto.CreateMessageRequest
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.TestEventStream
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.TimeUnit

@DisplayName("새 메시지 실시간 통합 테스트")
class MessageRealtimeIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var testUserRepository: UserRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var messageWriteService: MessageWriteService

    @Autowired
    private lateinit var messageReplyWriteService: MessageReplyWriteService

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    @Qualifier(REALTIME_AFTER_COMMIT_TASK_EXECUTOR)
    private lateinit var afterCommitTaskExecutor: ThreadPoolTaskExecutor

    private val otherUser by lazy { testUserRepository.saveTestUser() }
    private val roomA by lazy { tagRepository.saveTestRoom("A").id!! }
    private val roomB by lazy { tagRepository.saveTestRoom("B").id!! }

    @Test
    @DisplayName("방에 메시지를 올리면 커밋한 뒤에 그 방을 연 사람만, 쓴 사람까지 본문과 이름이 없는 이벤트를 한 번씩 받는다")
    fun createMessage_inOneRoom_sendsOnlyIdsOnceAfterCommitToThatRoom() {
        // Given
        val streams =
            listOf(
                openConnected(viewer = user, screen = "roomId" to roomA),
                openConnected(viewer = otherUser, screen = "roomId" to roomA),
                openConnected(viewer = otherUser, screen = "roomId" to roomB),
                openConnected(viewer = otherUser),
            )

        // When
        val messageId =
            transactionTemplate.execute {
                createMessage(roomA).also { assertThat(receiveCreatedMessages(streams)).containsOnly(emptyList()) }
            }!!

        // Then
        val createdMessage = createdMessageOf(messageId, rootMessageId = messageId, MessageKind.MESSAGE, roomA)
        assertThat(receiveCreatedMessages(streams))
            .containsExactly(listOf(createdMessage), listOf(createdMessage), emptyList(), emptyList())
    }

    @Test
    @DisplayName("두 방에 함께 올린 메시지는 두 방을 연 사람이 두 방의 ID가 모두 담긴 이벤트를 한 번씩 받는다")
    fun createMessage_inTwoRooms_sendsOnceWithBothRoomsToEachRoom() {
        // Given
        val streams = listOf(roomA, roomB).map { openConnected(screen = "roomId" to it) }

        // When
        val messageId = createMessage(roomA, roomB)

        // Then
        val createdMessage = createdMessageOf(messageId, rootMessageId = messageId, MessageKind.MESSAGE, roomA, roomB)
        assertThat(receiveCreatedMessages(streams)).containsExactly(listOf(createdMessage), listOf(createdMessage))
    }

    @Test
    @DisplayName("답글의 답글을 달면 방을 연 사람이 맨 위 메시지의 ID와 방이 담긴 REPLY 이벤트를 받는다")
    fun createReply_belowReply_sendsRootMessageAndItsRooms() {
        // Given
        val rootMessageId = createMessage(roomA)
        val parentReplyId = createReply(rootMessageId)
        val stream = openConnected(screen = "roomId" to roomA)

        // When
        val replyId = createReply(parentReplyId)

        // Then
        assertThat(receiveCreatedMessages(listOf(stream)))
            .containsExactly(listOf(createdMessageOf(replyId, rootMessageId, MessageKind.REPLY, roomA)))
    }

    @ParameterizedTest
    @EnumSource(MessageKind::class, names = ["POST", "LINE"])
    @DisplayName("방이 없는 글의 대표 메시지나 줄 댓글을 저장만 하면 아무것도 오지 않고, 답글을 달면 그 글을 연 사람만 받는다")
    fun createReply_belowMessageOfPost_sendsOnlyToThatPost(rootKind: MessageKind) {
        // Given
        val (postId, otherPostId) = List(2) { postRepository.save(Post(title = "글", content = "내용", author = otherUser)).id!! }
        val streams = listOf(postId, otherPostId).map { openConnected(screen = "postId" to it) }
        val rootMessageId = saveRootMessage(rootKind, postId = postId)

        // When
        val replyId = createReply(rootMessageId)

        // Then
        assertThat(receiveCreatedMessages(streams))
            .containsExactly(listOf(createdMessageOf(replyId, rootMessageId, MessageKind.REPLY)), emptyList())
    }

    @ParameterizedTest
    @EnumSource(MessageKind::class, names = ["LINK", "MESSAGE"])
    @DisplayName("맨 위 메시지나 답글에 링크가 있는 대화에 답글을 달면 그 링크를 연 사람만 받고, 링크가 없는 대화의 답글은 받지 않는다")
    fun createReply_inConversationWithLink_sendsOnlyToThatLink(rootKind: MessageKind) {
        // Given
        val (linkId, otherLinkId) =
            List(2) { linkRepository.save(Link(title = "링크", url = "https://example.com/$it", summary = "요약")).id!! }
        val streams = listOf(linkId, otherLinkId).map { openConnected(screen = "linkId" to it) }
        val rootMessageId = saveRootMessage(rootKind, roomA, linkId = linkId.takeIf { rootKind == MessageKind.LINK })
        val linkedReplyCount = if (rootKind == MessageKind.LINK) 0 else 2
        repeat(linkedReplyCount) {
            messageRepository.saveReply(
                Message(MessageKind.REPLY, otherUser.id!!, "답글", emptyList(), rootMessageId, rootMessageId, linkId = linkId),
            )
        }

        // When
        createReply(createMessage(roomA))
        val replyId = createReply(rootMessageId)

        // Then
        assertThat(receiveCreatedMessages(streams))
            .containsExactly(listOf(createdMessageOf(replyId, rootMessageId, MessageKind.REPLY, roomA)), emptyList())
    }

    @Test
    @DisplayName("방 A를 보다가 같은 connectionId로 방 B를 열면 B의 이벤트만 받는다")
    fun openEventStream_sameConnectionIdForOtherRoom_receivesOnlyNewRoom() {
        // Given
        val connectionId = UUID.randomUUID()
        val roomAStream = openConnected(connectionId, screen = "roomId" to roomA)
        val roomBStream = openConnected(connectionId, screen = "roomId" to roomB)

        // When
        createMessage(roomA)
        val messageId = createMessage(roomB)

        // Then
        assertThat(receiveCreatedMessages(listOf(roomBStream)))
            .containsExactly(listOf(createdMessageOf(messageId, rootMessageId = messageId, MessageKind.MESSAGE, roomB)))
        assertThat(roomAStream.readUntilEnd()).doesNotContain("message-created")
    }

    // 작업 스레드가 하나라 빈 작업이 끝나면 앞서 넘긴 작업도 모두 끝나 있다. 그 뒤에 보낸 이벤트가 올 때까지 받은 것을 모은다.
    private fun receiveCreatedMessages(streams: List<TestEventStream>): List<List<Map<String, Any>>> {
        afterCommitTaskExecutor.submit {}.get(10, TimeUnit.SECONDS)
        connectionRegistry.sendToUsers(setOf(user.id!!, otherUser.id!!), RealtimeEvent("all-sent", emptyMap<String, Any>()))
        return streams.map { stream ->
            generateSequence { stream.nextEvent() }.takeWhile { it.name != "all-sent" }
                .filter { it.name == "message-created" }
                .map { jacksonObjectMapper().readValue<Map<String, Any>>(it.data!!) }
                .map { it + ("roomIds" to (it.getValue("roomIds") as List<*>).sortedBy { roomId -> roomId.toString() }) }
                .toList()
        }
    }

    private fun createdMessageOf(
        messageId: UUID,
        rootMessageId: UUID,
        kind: MessageKind,
        vararg roomIds: UUID,
    ): Map<String, Any> =
        mapOf(
            "messageId" to messageId.toString(),
            "rootMessageId" to rootMessageId.toString(),
            "kind" to kind.name,
            "roomIds" to roomIds.map { it.toString() }.sorted(),
        )

    private fun createMessage(vararg roomIds: UUID): UUID =
        messageWriteService.createMessage(user.id!!, CreateMessageRequest(roomIds.toList(), "본문")).id

    private fun createReply(parentMessageId: UUID): UUID =
        messageReplyWriteService.createReply(user.id!!, parentMessageId, CreateMessageReplyRequest("답글")).id

    private fun saveRootMessage(
        kind: MessageKind,
        vararg roomIds: UUID,
        postId: UUID? = null,
        linkId: UUID? = null,
    ): UUID =
        messageWriteService.saveRootMessage(Message(kind, otherUser.id!!, "본문", postId = postId, linkId = linkId), roomIds.toList()).id!!
}
