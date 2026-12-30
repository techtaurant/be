package com.techtaurant.mainserver.room.infrastructure.out

import com.techtaurant.mainserver.common.jooq.containsIgnoreCase
import com.techtaurant.mainserver.jooq.tables.RoomMembers.Companion.ROOM_MEMBERS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.room.dto.RoomCursor
import com.techtaurant.mainserver.room.entity.Room
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.Table
import org.jooq.impl.DSL
import org.jooq.impl.SQLDataType
import org.springframework.stereotype.Repository
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@Repository
class RoomJooqRepository(
    private val dsl: DSLContext,
) : RoomRepository {
    override fun findById(roomId: UUID): Room? =
        dsl.select(TAGS.ID, TAGS.NAME, TAGS.DESCRIPTION)
            .from(TAGS)
            .where(TAGS.ID.eq(roomId))
            .fetchOne { it.toRoom() }

    override fun updateRoom(
        roomId: UUID,
        name: String?,
        description: String?,
    ) {
        dsl.update(TAGS)
            .set(TAGS.UPDATED_AT_UTC, OffsetDateTime.now(ZoneOffset.UTC))
            .apply {
                name?.let { set(TAGS.NAME, it) }
                description?.let { set(TAGS.DESCRIPTION, it.takeIf(String::isNotBlank)) }
            }
            .where(TAGS.ID.eq(roomId))
            .execute()
    }

    override fun countByIds(roomIds: Collection<UUID>): Int = dsl.fetchCount(TAGS, TAGS.ID.`in`(roomIds))

    override fun findVisibleRoomsWithMemberCount(
        keyword: String?,
        cursor: RoomCursor?,
        onlineCountByRoomId: Map<UUID, Int>,
        limit: Int,
    ): List<RoomWithMemberCount> {
        val countedMembers = DSL.count().cast(Long::class.java).`as`("member_count")
        val memberCounts =
            DSL.select(ROOM_MEMBERS.TAG_ID, countedMembers)
                .from(ROOM_MEMBERS)
                .where(ROOM_MEMBERS.JOINED_AT_UTC.isNotNull)
                .groupBy(ROOM_MEMBERS.TAG_ID)
                .asTable("room_member_counts")
        val memberCount = DSL.coalesce(memberCounts.field(countedMembers), 0L)
        val onlineRooms = onlineRoomsTable(onlineCountByRoomId)
        val onlineRoomId = DSL.field(DSL.name(ONLINE_ROOMS, ONLINE_ROOM_ID), TAGS.ID.dataType)
        val onlineCount = DSL.coalesce(DSL.field(DSL.name(ONLINE_ROOMS, ONLINE_COUNT), SQLDataType.INTEGER), 0)

        return dsl.select(TAGS.ID, TAGS.NAME, TAGS.DESCRIPTION, memberCount)
            .from(TAGS)
            .leftJoin(memberCounts)
            .on(memberCounts.field(ROOM_MEMBERS.TAG_ID)!!.eq(TAGS.ID))
            .leftJoin(onlineRooms)
            .on(onlineRoomId.eq(TAGS.ID))
            .where(RoomConditions.visibleRoom())
            .and(keyword?.let { containsIgnoreCase(TAGS.NAME, it) } ?: DSL.noCondition())
            .and(cursor?.let { afterCursor(onlineCount, memberCount, it) } ?: DSL.noCondition())
            .orderBy(onlineCount.desc(), memberCount.desc(), TAGS.ID.asc())
            .limit(limit)
            .fetch { RoomWithMemberCount(room = it.toRoom(), memberCount = requireNotNull(it[memberCount])) }
    }

    private fun onlineRoomsTable(onlineCountByRoomId: Map<UUID, Int>): Table<Record> {
        val (roomIds, onlineCounts) = onlineCountByRoomId.toList().unzip()
        return DSL.table(
            "unnest({0}, {1})",
            DSL.value(roomIds.toTypedArray(), SQLDataType.UUID.array()),
            DSL.value(onlineCounts.toTypedArray(), SQLDataType.INTEGER.array()),
        ).`as`(ONLINE_ROOMS, ONLINE_ROOM_ID, ONLINE_COUNT)
    }

    private fun afterCursor(
        onlineCount: Field<Int>,
        memberCount: Field<Long>,
        cursor: RoomCursor,
    ): Condition {
        val afterMemberCount = memberCount.lt(cursor.memberCount).or(memberCount.eq(cursor.memberCount).and(TAGS.ID.gt(cursor.id)))
        return onlineCount.lt(cursor.onlineCount).or(onlineCount.eq(cursor.onlineCount).and(afterMemberCount))
    }

    private fun Record.toRoom(): Room =
        Room(
            id = requireNotNull(this[TAGS.ID]),
            name = requireNotNull(this[TAGS.NAME]),
            description = this[TAGS.DESCRIPTION],
        )

    private companion object {
        const val ONLINE_ROOMS = "online_rooms"
        const val ONLINE_ROOM_ID = "room_id"
        const val ONLINE_COUNT = "online_count"
    }
}
