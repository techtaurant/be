package com.techtaurant.mainserver.room

import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.entity.RoomMember
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.user.entity.User
import java.time.Instant
import java.util.UUID

// 방 테스트마다 같은 방과 참여 저장 코드를 복사하지 않으려고 한 곳에 둔다.
fun TagRepository.saveTestRoom(
    name: String = "Kotlin",
    roomId: UUID? = null,
): Tag = save(Tag(name).apply { id = roomId })

fun MessageRepository.saveTestRoomMessage(
    rooms: List<Tag>,
    author: User,
    content: String,
    createdAt: Instant,
    kind: MessageKind = MessageKind.MESSAGE,
    postId: UUID? = null,
    messageId: UUID? = null,
    linkId: UUID? = null,
): UUID {
    val message =
        Message(kind, requireNotNull(author.id), content, postId = postId, linkId = linkId, createdAt = createdAt).apply { id = messageId }
    return requireNotNull(saveRootMessage(message, rooms.map { requireNotNull(it.id) }).id)
}

fun RoomMemberRepository.saveTestRoomMember(
    room: Tag,
    user: User,
    joinedAt: Instant = Instant.now(),
    lastReadAt: Instant = joinedAt,
) = insertIfAbsent(listOf(testRoomMember(room, user, joinedAt = joinedAt, lastReadAt = lastReadAt)))

fun RoomMemberRepository.saveTestLeftRoomMember(
    room: Tag,
    user: User,
    lastReadAt: Instant = Instant.now(),
) = insertIfAbsent(listOf(testRoomMember(room, user, joinedAt = null, lastReadAt = lastReadAt)))

private fun testRoomMember(
    room: Tag,
    user: User,
    joinedAt: Instant?,
    lastReadAt: Instant,
): RoomMember = RoomMember(tagId = requireNotNull(room.id), userId = requireNotNull(user.id), joinedAt = joinedAt, lastReadAt = lastReadAt)
