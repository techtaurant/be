package com.techtaurant.mainserver.realtime.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.config.REALTIME_AFTER_COMMIT_TASK_EXECUTOR
import com.techtaurant.mainserver.config.RealtimeProperties
import com.techtaurant.mainserver.message.application.MessageCreatedEvent
import com.techtaurant.mainserver.message.application.MessageReplyWriteService
import com.techtaurant.mainserver.message.application.MessageWriteService
import com.techtaurant.mainserver.message.dto.CreateMessageReplyRequest
import com.techtaurant.mainserver.message.dto.CreateMessageRequest
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.saveTestRoomMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.TestEventStream
import com.techtaurant.mainserver.room.application.RoomMembershipService
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomUnreadCountRepository
import com.techtaurant.mainserver.room.saveTestLeftRoomMember
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

@DisplayName("참여한 방의 안 읽은 수 실시간 통합 테스트")
class RoomUnreadCountRealtimeIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var testUserRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var messageWriteService: MessageWriteService

    @Autowired
    private lateinit var messageReplyWriteService: MessageReplyWriteService

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var roomMembershipService: RoomMembershipService

    @Autowired
    private lateinit var roomUnreadCountRepository: RoomUnreadCountRepository

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    @Qualifier(REALTIME_AFTER_COMMIT_TASK_EXECUTOR)
    private lateinit var afterCommitTaskExecutor: ThreadPoolTaskExecutor

    private val joinedAt = Instant.now().minusSeconds(3600)
    private val author by lazy { testUserRepository.saveTestUser() }
    private val otherUser by lazy { testUserRepository.saveTestUser() }

    @Test
    @DisplayName("홈에 있는 참여자는 다른 사람이 방에 올린 메시지가 커밋된 뒤에 그 방의 안 읽은 수 1을 받는다")
    fun createMessage_participantAtHome_sendsUnreadCountAfterCommit() {
        // Given
        val room = saveRoom(user)
        val streams = listOf(openConnected())

        // When
        transactionTemplate.execute {
            createMessage(author, room)
            assertThat(receiveUnreadCounts(streams)).containsOnly(emptyList())
        }

        // Then
        assertThat(receiveUnreadCounts(streams)).containsExactly(listOf(unreadCountOf(room, 1)))
    }

    @Test
    @DisplayName("참여하지 않은 사람, 나간 사람, 알림을 끈 사람, 쓴 사람은 받지 않고 다른 참여자만 받는다")
    fun createMessage_notRecipients_sendsOnlyToOtherParticipant() {
        // Given
        val (notJoinedUser, leftUser, mutedUser) = List(3) { testUserRepository.saveTestUser() }
        val room = saveRoom(user, mutedUser, author)
        roomMemberRepository.saveTestLeftRoomMember(room, leftUser, joinedAt)
        roomMembershipService.muteRoom(mutedUser.id!!, room.id!!)
        val streams = listOf(user, notJoinedUser, leftUser, mutedUser, author).map { openConnected(viewer = it) }

        // When
        createMessage(author, room)

        // Then
        assertThat(receiveUnreadCounts(streams))
            .containsExactly(listOf(unreadCountOf(room, 1)), emptyList(), emptyList(), emptyList(), emptyList())
    }

    @Test
    @DisplayName("쓴 사람을 차단한 참여자는 늘어난 수를 받지 않고, 차단하지 않은 참여자는 늘어난 수를 받는다")
    fun createMessage_authorBannedByParticipant_doesNotSendIncreasedCount() {
        // Given
        val room = saveRoom(user, otherUser)
        createMessage(testUserRepository.saveTestUser(), room)
        userBanRepository.save(UserBan(user = user, bannedUser = author))
        val streams = listOf(user, otherUser).map { openConnected(viewer = it) }

        // When
        createMessage(author, room)

        // Then
        val (countsOfBanningUser, countsOfOtherUser) = receiveUnreadCounts(streams)
        assertThat(countsOfBanningUser).allMatch { it == unreadCountOf(room, 1) }
        assertThat(countsOfOtherUser).containsExactly(unreadCountOf(room, 2))
    }

    @Test
    @DisplayName("방의 대화에 답글을 달면 받지 않고, 이어서 맨 위 메시지를 올리면 한 번 받는다")
    fun createReply_inJoinedRoom_sendsNothing() {
        // Given
        val room = saveRoom(user)
        val rootMessageId = createMessage(author, room)
        val streams = listOf(openConnected())

        // When
        messageReplyWriteService.createReply(author.id!!, rootMessageId, CreateMessageReplyRequest("답글"))
        createMessage(author, room)

        // Then
        assertThat(receiveUnreadCounts(streams)).containsExactly(listOf(unreadCountOf(room, 2)))
    }

    @Test
    @DisplayName("그 방을 보고 있는 연결은 받지 않고, 같은 사용자의 홈과 다른 방을 보는 연결은 받는다")
    fun createMessage_participantViewingRoom_sendsOnlyToOtherTabs() {
        // Given
        val (room, otherRoom) = List(2) { saveRoom(user) }
        val streams = listOf("roomId" to room.id!!, null, "roomId" to otherRoom.id!!).map { openConnected(screen = it) }

        // When
        createMessage(author, room)

        // Then
        val unreadCount = listOf(unreadCountOf(room, 1))
        assertThat(receiveUnreadCounts(streams)).containsExactly(emptyList(), unreadCount, unreadCount)
    }

    @Test
    @DisplayName("두 방에 함께 올린 메시지는 참여한 방마다 하나씩 오고, 세지 않을 메시지를 뺀 100까지의 수가 참여한 방 목록과 같다")
    fun createMessage_inTwoRooms_sendsSameCountsAsMyRooms() {
        // Given
        val room = saveRoom(user, otherUser)
        val busyRoom = saveRoom(user)
        val bannedUser = testUserRepository.saveTestUser()
        userBanRepository.save(UserBan(user = user, bannedUser = bannedUser))
        saveMessage(room, user)
        saveMessage(room, bannedUser)
        saveMessage(room, author, deletedAt = Instant.now())
        saveMessage(room, author, createdAt = joinedAt.minusSeconds(60))
        val privatePost = postRepository.save(Post(title = "글", content = "본문", author = author, status = PostStatusEnum.PRIVATE))
        saveMessage(room, author, postId = privatePost.id)
        repeat(100) { saveMessage(busyRoom, author) }
        val streams = listOf(openConnected(), openConnected(screen = "roomId" to busyRoom.id!!), openConnected(viewer = otherUser))

        // When
        createMessage(author, room, busyRoom)

        // Then
        val (homeCounts, busyRoomTabCounts, otherUserCounts) = receiveUnreadCounts(streams)
        assertThat(homeCounts)
            .containsExactlyInAnyOrder(unreadCountOf(room, 1), unreadCountOf(busyRoom, 100))
            .containsExactlyInAnyOrderElementsOf(findUnreadCountsInMyRooms())
        assertThat(busyRoomTabCounts).containsExactly(unreadCountOf(room, 1))
        assertThat(otherUserCounts).containsExactly(unreadCountOf(room, 3))
    }

    @Test
    @DisplayName("한 탭에서 마지막 메시지까지 읽으면 그 방을 보는 탭까지 내 모든 탭이 0을 받고, 다른 참여자는 받지 않는다")
    fun markRoomRead_lastMessage_sendsZeroToAllMyTabs() {
        // Given
        val room = saveRoom(user, otherUser)
        val lastMessageId = List(2) { createMessage(author, room) }.last()
        val streams = listOf(openConnected(), openConnected(screen = "roomId" to room.id!!), openConnected(viewer = otherUser))

        // When
        jwtTokenProvider.requestAs(user).contentType(ContentType.JSON).body(mapOf("lastReadMessageId" to lastMessageId))
            .patch("/api/rooms/{roomId}/read", room.id).then().statusCode(204)

        // Then
        val zero = listOf(unreadCountOf(room, 0))
        assertThat(receiveUnreadCounts(streams)).containsExactly(zero, zero, emptyList())
    }

    @Test
    @DisplayName("읽은 위치가 앞으로 옮겨져 커밋된 뒤에만 받고, 롤백되거나 옮겨지지 않았거나 알림을 끈 방이면 받지 않는다")
    fun markRoomRead_positionNotAdvanced_sendsNothing() {
        // Given
        val room = saveRoom(user)
        val messageIds = (1L..3L).map { saveMessage(room, author, createdAt = joinedAt.plusSeconds(it)) }
        val streams = listOf(openConnected())

        // When & Then
        transactionTemplate.execute {
            markRoomRead(room, messageIds[2])
            it.setRollbackOnly()
        }
        transactionTemplate.execute {
            markRoomRead(room, messageIds[1])
            assertThat(receiveUnreadCounts(streams)).containsOnly(emptyList())
        }
        markRoomRead(room, messageIds[1])
        markRoomRead(room, messageIds[0])
        assertThat(receiveUnreadCounts(streams)).containsExactly(listOf(unreadCountOf(room, 1)))

        // When & Then
        roomMembershipService.muteRoom(user.id!!, room.id!!)
        markRoomRead(room, messageIds[2])
        assertThat(receiveUnreadCounts(streams)).containsOnly(emptyList())
    }

    @Test
    @DisplayName("접속한 사람이 없으면 조회하지 않고, 방 하나에 참여자 1명일 때와 방 두 개에 20명일 때 커밋 뒤 작업의 SQL 수가 같다")
    fun sendUnreadCounts_moreParticipants_keepsStatementCount() {
        // Given
        val participants = List(20) { testUserRepository.saveTestUser() }.toTypedArray()
        val (room, otherRoom) = List(2) { saveRoom(*participants) }

        // When & Then
        assertThat(countStatementsAfterCommit(createMessage(author, room), connectedUsers = emptyList())).isZero()
        assertThat(countStatementsAfterCommit(createMessage(author, room), connectedUsers = participants.take(1)))
            .isPositive()
            .isEqualTo(countStatementsAfterCommit(createMessage(author, room, otherRoom), connectedUsers = participants.toList()))
    }

    // 작업 스레드의 조회는 세지 못하므로, 커밋 뒤 작업을 모아 테스트 스레드에서 실행한다.
    private fun countStatementsAfterCommit(
        messageId: UUID,
        connectedUsers: List<User>,
    ): Int {
        val registry = RealtimeConnectionRegistry(RealtimeProperties(), RoomOnlineCounter()) { it.run() }
        connectedUsers.forEach { registry.openConnection(it.id!!, UUID.randomUUID()) }
        val afterCommitTasks = mutableListOf<Runnable>()
        val broadcaster = RealtimeEventBroadcaster(registry)
        val listener =
            RoomRealtimeListener(registry, messageRepository, roomUnreadCountRepository, broadcaster) { afterCommitTasks += it }

        val callbackStatementCount = sqlStatementCounter.countStatements { listener.sendUnreadCounts(MessageCreatedEvent(messageId)) }
        assertThat(callbackStatementCount).isZero()
        return sqlStatementCounter.countStatements { afterCommitTasks.forEach { it.run() } }
    }

    // 작업 스레드가 하나라 빈 작업이 끝나면 앞서 넘긴 작업도 모두 끝나 있다. 그 뒤에 보낸 이벤트가 올 때까지 받은 것을 모은다.
    private fun receiveUnreadCounts(streams: List<TestEventStream>): List<List<Map<String, Any>>> {
        afterCommitTaskExecutor.submit {}.get(10, TimeUnit.SECONDS)
        val userIds = testUserRepository.findAll().map { it.id!! }.toSet()
        connectionRegistry.sendToUsers(userIds, RealtimeEvent("all-sent", emptyMap<String, Any>()))
        return streams.map { stream ->
            generateSequence { stream.nextEvent() }.takeWhile { it.name != "all-sent" }
                .filter { it.name == "room-unread-count-changed" }
                .map { jacksonObjectMapper().readValue<Map<String, Any>>(it.data!!) }
                .toList()
        }
    }

    private fun unreadCountOf(
        room: Tag,
        unreadCount: Int,
    ): Map<String, Any> = mapOf("roomId" to room.id.toString(), "unreadCount" to unreadCount)

    private fun findUnreadCountsInMyRooms(): List<Map<String, Any>> =
        jwtTokenProvider.requestAs(user).get("/api/users/me/rooms")
            .then().statusCode(200).extract().path<List<Map<String, Any>>>("data")
            .map { mapOf("roomId" to it.getValue("id"), "unreadCount" to it.getValue("unreadCount")) }

    private fun saveRoom(vararg participants: User): Tag =
        tagRepository.saveTestRoom("방-${UUID.randomUUID()}").also { room ->
            participants.forEach { roomMemberRepository.saveTestRoomMember(room, it, joinedAt) }
        }

    private fun createMessage(
        author: User,
        vararg rooms: Tag,
    ): UUID = messageWriteService.createMessage(author.id!!, CreateMessageRequest(rooms.map { it.id!! }, "본문")).id

    private fun saveMessage(
        room: Tag,
        author: User,
        createdAt: Instant = joinedAt.plusSeconds(60),
        postId: UUID? = null,
        deletedAt: Instant? = null,
    ): UUID = messageRepository.saveTestRoomMessage(listOf(room), author, createdAt, postId, deletedAt)

    private fun markRoomRead(
        room: Tag,
        lastReadMessageId: UUID,
    ) = roomMembershipService.markRoomRead(user.id!!, room.id!!, lastReadMessageId)
}
