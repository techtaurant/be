package com.techtaurant.mainserver.room.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.RoomMembers.Companion.ROOM_MEMBERS
import com.techtaurant.mainserver.room.entity.RoomMember
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.ZoneOffset
import java.util.UUID

@Repository
class RoomMemberJooqRepository(
    private val dsl: DSLContext,
) : RoomMemberRepository {
    override fun insertIfAbsent(roomMembers: List<RoomMember>) {
        roomMembers.forEach { roomMember ->
            dsl.insertInto(ROOM_MEMBERS)
                .set(ROOM_MEMBERS.ID, roomMember.id ?: UuidCreator.getTimeOrderedEpoch())
                .set(ROOM_MEMBERS.TAG_ID, roomMember.tagId)
                .set(ROOM_MEMBERS.USER_ID, roomMember.userId)
                .set(ROOM_MEMBERS.JOINED_AT_UTC, roomMember.joinedAt?.atOffset(ZoneOffset.UTC))
                .set(ROOM_MEMBERS.LAST_READ_AT_UTC, roomMember.lastReadAt.atOffset(ZoneOffset.UTC))
                .set(ROOM_MEMBERS.CREATED_AT_UTC, roomMember.createdAt.atOffset(ZoneOffset.UTC))
                .set(ROOM_MEMBERS.UPDATED_AT_UTC, roomMember.updatedAt.atOffset(ZoneOffset.UTC))
                .onConflict(ROOM_MEMBERS.TAG_ID, ROOM_MEMBERS.USER_ID)
                .doNothing()
                .execute()
        }
    }

    override fun findTagIdsWithMembers(tagIds: Collection<UUID>): Set<UUID> =
        dsl.selectDistinct(ROOM_MEMBERS.TAG_ID)
            .from(ROOM_MEMBERS)
            .where(ROOM_MEMBERS.TAG_ID.`in`(tagIds))
            .and(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull)
            .fetch(ROOM_MEMBERS.TAG_ID)
            .filterNotNull()
            .toSet()

    override fun countMembersByRoomIds(roomIds: Collection<UUID>): Map<UUID, Long> {
        if (roomIds.isEmpty()) return emptyMap()

        val memberCountByRoomId =
            dsl.select(ROOM_MEMBERS.TAG_ID, DSL.count())
                .from(ROOM_MEMBERS)
                .where(ROOM_MEMBERS.TAG_ID.`in`(roomIds))
                .and(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull)
                .groupBy(ROOM_MEMBERS.TAG_ID)
                .fetch()
                .associate { requireNotNull(it.value1()) to it.value2().toLong() }
        return roomIds.associateWith { memberCountByRoomId[it] ?: 0L }
    }
}
