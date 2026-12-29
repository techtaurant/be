package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.dto.MessageTimelinePosition
import com.techtaurant.mainserver.message.enums.MessageKind
import java.util.UUID

interface RoomTimelineRepository {
    /** 커서에서 가까운 것부터 준다. 커서가 없으면 가장 최근 것부터이고, [kinds]가 비었으면 종류를 거르지 않는다. */
    fun findRootMessages(
        roomId: UUID,
        viewerId: UUID?,
        kinds: List<MessageKind>,
        cursor: MessageTimelineCursor?,
        limit: Int,
    ): List<MessageTimelinePosition>
}
