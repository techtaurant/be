package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.awaitRequestWaitingForThisTransaction
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.message.saveTestRoomMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.application.RoomMembershipService
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestLeftRoomMember
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("방 읽음 처리 통합 테스트")
class MarkRoomReadIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var roomMembershipService: RoomMembershipService

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    private val joinedAt = Instant.parse("2026-12-01T10:00:00Z")
    private val viewer by lazy { userRepository.saveTestUser() }
    private val author by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("세 메시지 가운데 두 번째까지 읽으면 1이 남고, 첫 번째 메시지로 다시 읽어도 늘지 않으며, 다른 방과 다른 사람의 수는 그대로다")
    fun markRoomRead_earlierMessageAfterLater_movesOnlyMyPositionForward() {
        // Given
        val room = saveJoinedRoom("읽는 방")
        val otherRoom = saveJoinedRoom("다른 방")
        val otherMember = userRepository.saveTestUser()
        roomMemberRepository.saveTestRoomMember(room, otherMember, joinedAt)
        val messageIds = (1..3).map { saveMessage(room, otherRoom, minute = it) }

        // When & Then
        assertMarkedRead(room, messageIds[1])
        assertThat(unreadCountByRoomName()).isEqualTo(mapOf("읽는 방" to 1, "다른 방" to 3))
        assertMarkedRead(room, messageIds[0])
        assertThat(unreadCountByRoomName()).isEqualTo(mapOf("읽는 방" to 1, "다른 방" to 3))
        assertMarkedRead(room, messageIds[2])
        assertThat(unreadCountByRoomName()).isEqualTo(mapOf("읽는 방" to 0, "다른 방" to 3))
        assertThat(unreadCountByRoomName(otherMember)).isEqualTo(mapOf("읽는 방" to 3))
    }

    @Test
    @DisplayName("마지막 메시지까지 읽는 동안 첫 번째 메시지로 읽는 요청이 끼어들어도 안 읽은 수가 다시 늘지 않는다")
    fun markRoomRead_concurrentEarlierMessage_keepsLaterPosition() {
        // Given
        val room = saveJoinedRoom("Kotlin")
        val messageIds = (1..3).map { saveMessage(room, minute = it) }

        // When
        val earlierRequest =
            transactionTemplate.execute {
                roomMembershipService.markRoomRead(viewer.id!!, room.id!!, messageIds.last())
                CompletableFuture
                    .runAsync { assertMarkedRead(room, messageIds.first()) }
                    .also { jdbcTemplate.awaitRequestWaitingForThisTransaction(it) }
            }

        // Then
        assertThat(earlierRequest).succeedsWithin(10, TimeUnit.SECONDS)
        assertThat(unreadCountByRoomName()).isEqualTo(mapOf("Kotlin" to 0))
    }

    @Test
    @DisplayName("알림을 끈 방도 읽은 위치가 옮겨져, 다시 켜도 읽은 메시지가 안 읽음으로 돌아오지 않는다")
    fun markRoomRead_mutedRoom_movesPosition() {
        // Given
        val room = saveJoinedRoom("Kotlin")
        val messageIds = (1..3).map { saveMessage(room, minute = it) }
        roomMembershipService.muteRoom(viewer.id!!, room.id!!)

        // When
        assertMarkedRead(room, messageIds.last())

        // Then
        roomMembershipService.unmuteRoom(viewer.id!!, room.id!!)
        assertThat(unreadCountByRoomName()).isEqualTo(mapOf("Kotlin" to 0))
    }

    @Test
    @DisplayName("참여한 적 없는 방이나 알림을 끄고 나간 방을 읽어도 성공하고, 기록이 생기거나 바뀌지 않는다")
    fun markRoomRead_notJoined_changesNothing() {
        // Given
        val room = tagRepository.saveTestRoom()
        val messageId = saveMessage(room)
        val leftUser = userRepository.saveTestUser()
        roomMemberRepository.saveTestLeftRoomMember(room, leftUser, lastReadAt = joinedAt)
        roomMembershipService.muteRoom(leftUser.id!!, room.id!!)
        val membershipsBeforeReading = findMemberships()

        // When
        listOf(viewer, leftUser).forEach { assertMarkedRead(room, messageId, requester = it) }

        // Then
        assertThat(findMemberships()).hasSize(1).isEqualTo(membershipsBeforeReading)
    }

    @Test
    @DisplayName("지운 메시지까지 읽었다고 보내도 성공하고 그 메시지가 올라온 시각까지 읽은 것이 된다")
    fun markRoomRead_deletedMessage_movesPosition() {
        // Given
        val room = saveJoinedRoom("Kotlin")
        saveMessage(room, minute = 1)
        val deletedMessageId = saveMessage(room, minute = 2, deletedAt = Instant.now())
        saveMessage(room, minute = 3)

        // When
        assertMarkedRead(room, deletedMessageId)

        // Then
        assertThat(unreadCountByRoomName()).isEqualTo(mapOf("Kotlin" to 1))
    }

    @Test
    @DisplayName("다른 방의 메시지, 답글, 글과 함께 지워진 메시지, 없는 메시지로 읽으면 메시지를, 없는 방을 읽으면 방을 찾을 수 없다는 404를 받는다")
    fun markRoomRead_unknownMessageOrRoom_returnsNotFound() {
        // Given
        val room = saveJoinedRoom("Kotlin")
        val messageId = saveMessage(room)
        val otherRoomMessageId = saveMessage(saveJoinedRoom("다른 방"))
        val replyId = jdbcTemplate.insertTestMessage(author, parentMessageId = messageId)
        val post = postRepository.save(Post(title = "글", content = "본문", author = author, status = PostStatusEnum.PUBLISHED))
        val deletedPostMessageId = saveMessage(room, postId = post.id)
        jdbcTemplate.update("DELETE FROM posts WHERE id = ?", post.id)

        // When & Then
        listOf(otherRoomMessageId, replyId, deletedPostMessageId, UUID.randomUUID()).forEach {
            assertError(markRoomRead(room.id!!, it), MessageStatus.MESSAGE_NOT_FOUND)
        }
        assertError(markRoomRead(UUID.randomUUID(), messageId), RoomStatus.ROOM_NOT_FOUND)
    }

    @Test
    @DisplayName("어디까지 읽었는지 메시지 ID를 보내지 않으면 400을 받는다")
    fun markRoomRead_withoutMessageId_returnsBadRequest() {
        assertError(markRoomRead(saveJoinedRoom("Kotlin").id!!, messageId = null), DefaultStatus.BAD_REQUEST)
    }

    @Test
    @DisplayName("로그인하지 않고 방을 읽으면 401을 받는다")
    fun markRoomRead_anonymous_returnsUnauthorized() {
        // Given
        val room = tagRepository.saveTestRoom()
        val messageId = saveMessage(room)

        // When & Then
        assertError(markRoomRead(room.id!!, messageId, requester = null), JwtStatus.AUTHENTICATION_REQUIRED)
    }

    private fun saveJoinedRoom(name: String): Tag =
        tagRepository.saveTestRoom(name).also { roomMemberRepository.saveTestRoomMember(it, viewer, joinedAt) }

    private fun saveMessage(
        vararg rooms: Tag,
        minute: Int = 1,
        postId: UUID? = null,
        deletedAt: Instant? = null,
    ): UUID {
        val createdAt = joinedAt.plusSeconds(minute * 60L)
        return messageRepository.saveTestRoomMessage(rooms.toList(), author, createdAt, postId, deletedAt)
    }

    private fun unreadCountByRoomName(requester: User = viewer): Map<Any?, Any?> =
        jwtTokenProvider.requestAs(requester).get("/api/users/me/rooms")
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .path<List<Map<String, Any?>>>("data")
            .associate { it["name"] to it["unreadCount"] }

    private fun markRoomRead(
        roomId: UUID,
        messageId: UUID?,
        requester: User? = viewer,
    ): ValidatableResponse {
        val body = if (messageId == null) emptyMap<String, UUID>() else mapOf("lastReadMessageId" to messageId)
        return jwtTokenProvider.requestAs(requester).contentType(ContentType.JSON).body(body)
            .patch("/api/rooms/{roomId}/read", roomId).then()
    }

    private fun assertMarkedRead(
        room: Tag,
        messageId: UUID,
        requester: User = viewer,
    ) {
        markRoomRead(room.id!!, messageId, requester).statusCode(HttpStatus.NO_CONTENT.value())
    }

    private fun assertError(
        response: ValidatableResponse,
        status: StatusIfs,
    ) {
        response.statusCode(status.getHttpStatusCode()).body("status", equalTo(status.getCustomStatusCode()))
    }

    private fun findMemberships(): List<Map<String, Any?>> = jdbcTemplate.queryForList("SELECT * FROM room_members")
}
