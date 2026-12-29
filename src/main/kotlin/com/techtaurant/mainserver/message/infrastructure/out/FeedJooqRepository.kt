package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.message.dto.FeedCursor
import com.techtaurant.mainserver.message.enums.FeedSortType
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.ZoneOffset
import java.util.UUID

@Repository
class FeedJooqRepository(
    private val dsl: DSLContext,
) : FeedRepository {
    override fun findLatestMessageCursors(
        viewerId: UUID?,
        cursor: FeedCursor?,
        limit: Int,
    ): List<FeedCursor> =
        dsl.select(MESSAGES.CREATED_AT_UTC, MESSAGES.ID)
            .from(MESSAGES)
            .where(MessageConditions.visibleRootMessage(viewerId))
            .and(isAfter(cursor))
            .orderBy(MESSAGES.CREATED_AT_UTC.desc(), MESSAGES.ID.desc())
            .limit(limit)
            .fetch { (createdAt, id) -> FeedCursor(FeedSortType.LATEST, sortValue = 0, createdAt!!.toInstant(), id!!) }

    private fun isAfter(cursor: FeedCursor?): Condition {
        if (cursor == null) {
            return DSL.noCondition()
        }
        return DSL.row(MESSAGES.CREATED_AT_UTC, MESSAGES.ID).lt(cursor.createdAt.atOffset(ZoneOffset.UTC), cursor.id)
    }
}
