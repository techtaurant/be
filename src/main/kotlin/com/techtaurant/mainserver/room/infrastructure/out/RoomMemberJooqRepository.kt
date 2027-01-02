package com.techtaurant.mainserver.room.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.RoomMembers.Companion.ROOM_MEMBERS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.jooq.tables.records.RoomMembersRecord
import com.techtaurant.mainserver.room.entity.RoomMember
import org.jooq.DSLContext
import org.jooq.InsertSetMoreStep
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
class RoomMemberJooqRepository(
    private val dsl: DSLContext,
) : RoomMemberRepository {
    override fun insertIfAbsent(roomMembers: List<RoomMember>) {
        roomMembers.forEach { roomMember ->
            insertRoomMember(roomMember)
                .onConflict(ROOM_MEMBERS.TAG_ID, ROOM_MEMBERS.USER_ID)
                .doNothing()
                .execute()
        }
    }

    // 이미 참여 중이면 처음 참여한 시각과 읽은 위치를 지키려고, 참여하지 않은 행만 고친다.
    override fun join(roomMember: RoomMember) {
        insertRoomMember(roomMember)
            .onConflict(ROOM_MEMBERS.TAG_ID, ROOM_MEMBERS.USER_ID)
            .doUpdate()
            .set(ROOM_MEMBERS.JOINED_AT_UTC, DSL.excluded(ROOM_MEMBERS.JOINED_AT_UTC))
            .set(ROOM_MEMBERS.LAST_READ_AT_UTC, DSL.excluded(ROOM_MEMBERS.LAST_READ_AT_UTC))
            .set(ROOM_MEMBERS.UPDATED_AT_UTC, DSL.excluded(ROOM_MEMBERS.UPDATED_AT_UTC))
            .where(ROOM_MEMBERS.JOINED_AT_UTC.isNull)
            .execute()
    }

    // 행을 지우면 알림 끔이 사라지고, 나간 사람을 자동 참여가 다시 넣는다.
    override fun leave(
        roomId: UUID,
        userId: UUID,
    ) {
        dsl.update(ROOM_MEMBERS)
            .setNull(ROOM_MEMBERS.JOINED_AT_UTC)
            .set(ROOM_MEMBERS.UPDATED_AT_UTC, OffsetDateTime.now(ZoneOffset.UTC))
            .where(ROOM_MEMBERS.TAG_ID.eq(roomId))
            .and(ROOM_MEMBERS.USER_ID.eq(userId))
            .and(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull)
            .execute()
    }

    override fun mute(roomMember: RoomMember) {
        insertRoomMember(roomMember)
            .set(ROOM_MEMBERS.IS_MUTED, true)
            .onConflict(ROOM_MEMBERS.TAG_ID, ROOM_MEMBERS.USER_ID)
            .doUpdate()
            .set(ROOM_MEMBERS.IS_MUTED, true)
            .set(ROOM_MEMBERS.UPDATED_AT_UTC, DSL.excluded(ROOM_MEMBERS.UPDATED_AT_UTC))
            .where(ROOM_MEMBERS.IS_MUTED.eq(false))
            .execute()
    }

    override fun unmute(
        roomId: UUID,
        userId: UUID,
    ) {
        dsl.update(ROOM_MEMBERS)
            .set(ROOM_MEMBERS.IS_MUTED, false)
            .set(ROOM_MEMBERS.UPDATED_AT_UTC, OffsetDateTime.now(ZoneOffset.UTC))
            .where(ROOM_MEMBERS.TAG_ID.eq(roomId))
            .and(ROOM_MEMBERS.USER_ID.eq(userId))
            .and(ROOM_MEMBERS.IS_MUTED.eq(true))
            .execute()
    }

    override fun advanceLastReadAt(
        roomId: UUID,
        userId: UUID,
        lastReadAt: Instant,
    ): Boolean {
        val lastReadAtUtc = lastReadAt.atOffset(ZoneOffset.UTC)
        return dsl.update(ROOM_MEMBERS)
            .set(ROOM_MEMBERS.LAST_READ_AT_UTC, lastReadAtUtc)
            .set(ROOM_MEMBERS.UPDATED_AT_UTC, OffsetDateTime.now(ZoneOffset.UTC))
            .where(ROOM_MEMBERS.TAG_ID.eq(roomId))
            .and(ROOM_MEMBERS.USER_ID.eq(userId))
            .and(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull)
            .and(ROOM_MEMBERS.LAST_READ_AT_UTC.lt(lastReadAtUtc))
            .execute() > 0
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

    // 참여한 적이 없는 방에는 행이 없으므로, 방에서 시작해 내 행을 붙인다.
    override fun findViewerStates(
        userId: UUID,
        roomIds: Collection<UUID>,
    ): List<RoomViewerState> {
        if (roomIds.isEmpty()) return emptyList()

        return dsl.select(TAGS.ID, ROOM_MEMBERS.JOINED_AT_UTC, ROOM_MEMBERS.IS_MUTED)
            .from(TAGS)
            .leftJoin(ROOM_MEMBERS)
            .on(ROOM_MEMBERS.TAG_ID.eq(TAGS.ID).and(ROOM_MEMBERS.USER_ID.eq(userId)))
            .where(TAGS.ID.`in`(roomIds))
            .fetch {
                RoomViewerState(
                    roomId = requireNotNull(it[TAGS.ID]),
                    isJoined = it[ROOM_MEMBERS.JOINED_AT_UTC] != null,
                    isMuted = it[ROOM_MEMBERS.IS_MUTED] ?: false,
                )
            }
    }

    override fun findJoinedRooms(userId: UUID): List<JoinedRoom> =
        dsl.select(TAGS.ID, TAGS.NAME, ROOM_MEMBERS.IS_MUTED)
            .from(ROOM_MEMBERS)
            .join(TAGS).on(TAGS.ID.eq(ROOM_MEMBERS.TAG_ID))
            .where(ROOM_MEMBERS.USER_ID.eq(userId))
            .and(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull)
            .orderBy(ROOM_MEMBERS.JOINED_AT_UTC, TAGS.ID)
            .fetch {
                JoinedRoom(
                    id = requireNotNull(it[TAGS.ID]),
                    name = requireNotNull(it[TAGS.NAME]),
                    isMuted = requireNotNull(it[ROOM_MEMBERS.IS_MUTED]),
                )
            }

    private fun insertRoomMember(roomMember: RoomMember): InsertSetMoreStep<RoomMembersRecord> =
        dsl.insertInto(ROOM_MEMBERS)
            .set(ROOM_MEMBERS.ID, roomMember.id ?: UuidCreator.getTimeOrderedEpoch())
            .set(ROOM_MEMBERS.TAG_ID, roomMember.tagId)
            .set(ROOM_MEMBERS.USER_ID, roomMember.userId)
            .set(ROOM_MEMBERS.JOINED_AT_UTC, roomMember.joinedAt?.atOffset(ZoneOffset.UTC))
            .set(ROOM_MEMBERS.LAST_READ_AT_UTC, roomMember.lastReadAt.atOffset(ZoneOffset.UTC))
            .set(ROOM_MEMBERS.CREATED_AT_UTC, roomMember.createdAt.atOffset(ZoneOffset.UTC))
            .set(ROOM_MEMBERS.UPDATED_AT_UTC, roomMember.updatedAt.atOffset(ZoneOffset.UTC))
}
