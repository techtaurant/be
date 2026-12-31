package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.enums.MessageKind
import java.time.Instant
import java.util.UUID

interface RoomTimelineRepository {
    fun findRecentPublicMessages(
        roomIds: List<UUID>,
        limitPerRoom: Int,
    ): Map<UUID, List<RecentRoomMessage>>

    /** 커서에서 가까운 것부터 준다. 커서가 없으면 가장 최근 것부터이고, [kinds]가 비었으면 종류를 거르지 않는다. */
    fun findRootMessages(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<MessageTimelinePosition>

    /** 이 방에 남은 답글 알림 가운데 대화에서 그 답글이 보이는 것을 커서에서 가까운 것부터 준다. */
    fun findReplyNotices(
        roomId: UUID,
        viewerId: UUID?,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<RoomReplyNoticePosition>

    /** 맨 위 메시지가 이 방에 올라온 자리를 준다. 이 방에 없거나 볼 수 없으면 null이다. */
    fun findRootMessage(
        roomId: UUID,
        viewerId: UUID?,
        rootMessageId: UUID,
    ): MessageTimelinePosition?
}

data class RoomReplyNoticePosition(
    val reply: MessageTimelinePosition,
    val rootMessageId: UUID,
)

data class RecentRoomMessage(
    val roomId: UUID,
    val id: UUID,
    val kind: MessageKind,
    val authorName: String,
    val summary: String,
    val createdAt: Instant,
)
