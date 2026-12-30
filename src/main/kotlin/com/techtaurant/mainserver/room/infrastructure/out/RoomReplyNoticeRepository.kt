package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.room.entity.RoomReplyNotice

interface RoomReplyNoticeRepository {
    fun saveAll(notices: List<RoomReplyNotice>)
}
