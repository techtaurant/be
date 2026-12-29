package com.techtaurant.mainserver.room.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.room.dto.RoomInfoResponse
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.infrastructure.out.RoomParticipantRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomRepository
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

private const val MAX_RECENT_PARTICIPANTS = 30

@Service
@Transactional(readOnly = true)
class RoomInfoReadService(
    private val roomRepository: RoomRepository,
    private val linkRepository: LinkRepository,
    private val postRepository: PostRepository,
    private val roomParticipantRepository: RoomParticipantRepository,
    private val userSummaryReadService: UserSummaryReadService,
) {
    fun getRoomInfo(
        roomId: UUID,
        viewerId: UUID?,
    ): RoomInfoResponse {
        val room = roomRepository.findById(roomId) ?: throw ApiException(RoomStatus.ROOM_NOT_FOUND)
        val participantIds = roomParticipantRepository.findRecentParticipantIds(roomId, viewerId, MAX_RECENT_PARTICIPANTS)
        val participantById = userSummaryReadService.getUserSummaries(participantIds)
        return RoomInfoResponse(
            linkCount = linkRepository.countPublicLinksByTag(room.name),
            postCount = postRepository.countVisiblePostsByTagId(roomId, viewerId),
            // id를 읽은 뒤 계정이 지워진 사람은 찾을 수 없어 뺀다.
            recentParticipants = participantIds.mapNotNull { participantById[it] },
        )
    }
}
