package com.techtaurant.mainserver.room.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.RoomReplyNotices.Companion.ROOM_REPLY_NOTICES
import com.techtaurant.mainserver.room.entity.RoomReplyNotice
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.ZoneOffset

@Repository
class RoomReplyNoticeJooqRepository(
    private val dsl: DSLContext,
) : RoomReplyNoticeRepository {
    override fun saveAll(notices: List<RoomReplyNotice>) {
        if (notices.isEmpty()) {
            return
        }
        dsl.insertInto(
            ROOM_REPLY_NOTICES,
            ROOM_REPLY_NOTICES.ID,
            ROOM_REPLY_NOTICES.TAG_ID,
            ROOM_REPLY_NOTICES.REPLY_MESSAGE_ID,
            ROOM_REPLY_NOTICES.CREATED_AT_UTC,
            ROOM_REPLY_NOTICES.UPDATED_AT_UTC,
        )
            .valuesOfRows(
                notices.map {
                    DSL.row(
                        it.id ?: UuidCreator.getTimeOrderedEpoch(),
                        it.tagId,
                        it.replyMessageId,
                        it.createdAt.atOffset(ZoneOffset.UTC),
                        it.updatedAt.atOffset(ZoneOffset.UTC),
                    )
                },
            )
            .execute()
    }
}
