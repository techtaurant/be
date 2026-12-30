package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMessage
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
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID

@DisplayName("다른 방에 남기는 답글 알림 행 저장 통합 테스트")
class RoomReplyNoticeCreateIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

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

    private val author by lazy { userRepository.saveTestUser() }
    private val replier by lazy { userRepository.saveTestUser() }
    private val repliedRoom by lazy { tagRepository.saveTestRoom("Kotlin") }
    private val noticedRoom by lazy { tagRepository.saveTestRoom("Spring") }

    @Test
    @DisplayName("여러 방에 있는 메시지에 답글이나 답글의 답글을 달면, 답글을 쓴 시각의 행이 답글을 단 방을 뺀 방마다 하나씩 생긴다")
    fun createMessageReply_fromOneOfMessageRooms_insertsNoticeForEveryOtherRoom() {
        // Given
        val otherRoom = tagRepository.saveTestRoom("Database")
        val messageId = saveMessage(rooms = listOf(repliedRoom, noticedRoom, otherRoom))

        // When
        val reply = replyFrom(messageId, repliedRoom)
        val nestedReply = replyFrom(reply.id, noticedRoom, user = author)

        // Then
        assertThat(findNotices()).containsExactlyInAnyOrder(
            Notice(reply.id, noticedRoom.id!!, reply.createdAt),
            Notice(reply.id, otherRoom.id!!, reply.createdAt),
            Notice(nestedReply.id, repliedRoom.id!!, nestedReply.createdAt),
            Notice(nestedReply.id, otherRoom.id!!, nestedReply.createdAt),
        )
        val replyRoomCount = "SELECT count(*) FROM message_rooms WHERE message_id IN (?, ?)"
        assertThat(jdbcTemplate.queryForObject(replyRoomCount, Int::class.java, reply.id, nestedReply.id)).isZero()
    }

    @Test
    @DisplayName("방을 보내지 않거나, 방이 하나뿐인 메시지이거나, 그 메시지가 없는 방을 보내면 201이고 행이 생기지 않는다")
    fun createMessageReply_noticeNotPossible_insertsNoNotice() {
        // Given
        val otherRoom = tagRepository.saveTestRoom("Database")
        val sharedMessageId = saveMessage()
        val singleRoomMessageId = saveMessage(rooms = listOf(repliedRoom))

        // When
        listOf(
            sharedMessageId to null,
            singleRoomMessageId to repliedRoom.id,
            sharedMessageId to otherRoom.id,
            sharedMessageId to UUID.randomUUID(),
        ).forEach { (messageId, roomId) -> createReply(messageId, roomId).statusCode(HttpStatus.CREATED.value()) }

        // Then
        assertThat(findNotices()).isEmpty()
    }

    @Test
    @DisplayName("방 ID가 UUID 모양이 아니면 400이고 답글이 저장되지 않는다")
    fun createMessageReply_roomIdNotUuid_returnsBadRequest() {
        // Given
        val messageId = saveMessage()

        // When
        val response = createReply(messageId, "not-a-uuid")

        // Then
        response.statusCode(DefaultStatus.BAD_REQUEST.getHttpStatusCode())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        assertThat(jdbcTemplate.queryForList("SELECT id FROM messages WHERE author_id = ?", replier.id)).isEmpty()
    }

    @Test
    @DisplayName("행이 생긴 뒤 글, 맨 위 메시지, 답글, 알림을 보일 방을 DB에서 지우면 행이 남지 않는다")
    fun createMessageReply_referencedRowDeleted_removesNotice() {
        // Given
        val removedRoom = tagRepository.saveTestRoom("Database")
        val postId = postRepository.save(Post(title = "글", content = "본문", author = author, status = PostStatusEnum.PUBLISHED)).id!!
        val lineMessageId = saveMessage(kind = MessageKind.LINE, postId = postId)
        val deletedMessageId = saveMessage()
        val keptMessageId = saveMessage()
        val removedRoomMessageId = saveMessage(rooms = listOf(repliedRoom, removedRoom))
        val replyIds =
            listOf(lineMessageId, deletedMessageId, keptMessageId, removedRoomMessageId).map { replyFrom(it, repliedRoom).id }
        assertThat(findNotices().map { it.replyMessageId }).containsExactlyInAnyOrderElementsOf(replyIds)

        // When
        jdbcTemplate.update("DELETE FROM posts WHERE id = ?", postId)
        jdbcTemplate.update("DELETE FROM messages WHERE id IN (?, ?)", deletedMessageId, replyIds[2])
        jdbcTemplate.update("DELETE FROM tags WHERE id = ?", removedRoom.id)

        // Then
        assertThat(findNotices()).isEmpty()
    }

    private fun saveMessage(
        rooms: List<Tag> = listOf(repliedRoom, noticedRoom),
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
    ): UUID = messageRepository.saveTestRoomMessage(rooms, author, "본문", Instant.parse("2026-12-01T10:00:00Z"), kind, postId)

    private fun createReply(
        parentMessageId: UUID,
        roomId: Any?,
        user: User = replier,
    ): ValidatableResponse {
        val requestBody = listOfNotNull("content" to "답글", roomId?.let { "roomId" to it.toString() }).toMap()
        return jwtTokenProvider.requestAs(user).contentType(ContentType.JSON).body(requestBody)
            .post("/api/messages/{messageId}/replies", parentMessageId).then()
    }

    private fun replyFrom(
        parentMessageId: UUID,
        room: Tag,
        user: User = replier,
    ): SavedReply {
        val response = createReply(parentMessageId, room.id, user).statusCode(HttpStatus.CREATED.value()).extract()
        return SavedReply(UUID.fromString(response.path("data.id")), Instant.parse(response.path("data.createdAt")))
    }

    private fun findNotices(): List<Notice> =
        jdbcTemplate.query("SELECT reply_message_id, tag_id, created_at_utc FROM room_reply_notices") { row, _ ->
            Notice(
                replyMessageId = row.getObject("reply_message_id", UUID::class.java),
                roomId = row.getObject("tag_id", UUID::class.java),
                createdAt = row.getObject("created_at_utc", OffsetDateTime::class.java).toInstant(),
            )
        }

    private data class SavedReply(val id: UUID, val createdAt: Instant)

    private data class Notice(val replyMessageId: UUID, val roomId: UUID, val createdAt: Instant)
}
