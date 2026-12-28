package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.room.entity.RoomMember
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
class RoomMembershipService(
    private val roomMemberRepository: RoomMemberRepository,
) {
    @Transactional
    fun joinRoomsWithoutMembers(
        userId: UUID,
        tagIds: Collection<UUID>,
    ) {
        val tagIdsWithoutMembers = tagIds - roomMemberRepository.findTagIdsWithMembers(tagIds)
        val joinedAt = Instant.now()
        // 한 사람의 두 요청이 서로의 행을 기다리다 멈추지 않도록 같은 순서로 넣는다.
        val openers =
            tagIdsWithoutMembers.sorted().map { tagId ->
                RoomMember(tagId = tagId, userId = userId, joinedAt = joinedAt, lastReadAt = joinedAt)
            }
        roomMemberRepository.insertIfAbsent(openers)
    }
}
