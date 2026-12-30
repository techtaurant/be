package com.techtaurant.mainserver.notification.infrastructure.out

import com.techtaurant.mainserver.jooq.tables.NotificationArguments.Companion.NOTIFICATION_ARGUMENTS
import com.techtaurant.mainserver.jooq.tables.NotificationRecipients.Companion.NOTIFICATION_RECIPIENTS
import com.techtaurant.mainserver.jooq.tables.Notifications.Companion.NOTIFICATIONS
import com.techtaurant.mainserver.jooq.tables.UserBans.Companion.USER_BANS
import com.techtaurant.mainserver.jooq.tables.records.NotificationsRecord
import com.techtaurant.mainserver.notification.dto.NotificationCursor
import com.techtaurant.mainserver.notification.entity.Notification
import com.techtaurant.mainserver.notification.entity.NotificationRecipient
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Record
import org.jooq.impl.DSL
import org.jooq.impl.DSL.count
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Optional
import java.util.UUID

@Repository
class NotificationRecipientJooqRepository(
    private val dsl: DSLContext,
) : NotificationRecipientRepository {
    override fun save(recipient: NotificationRecipient): NotificationRecipient {
        val id = requireNotNull(recipient.id)
        val now = Instant.now().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC)
        // 조회한 뒤 다른 요청이 먼저 읽음 처리했을 수 있어, DB에 이미 있는 읽은 시각을 덮어쓰지 않고 그 값을 돌려받는다.
        val readAtUtc = DSL.coalesce(NOTIFICATION_RECIPIENTS.READ_AT_UTC, recipient.readAt?.atOffset(ZoneOffset.UTC))
        dsl.update(NOTIFICATION_RECIPIENTS)
            .set(NOTIFICATION_RECIPIENTS.READ_AT_UTC, readAtUtc)
            .set(NOTIFICATION_RECIPIENTS.UPDATED_AT_UTC, now)
            .where(NOTIFICATION_RECIPIENTS.ID.eq(id))
            .returning(NOTIFICATION_RECIPIENTS.READ_AT_UTC)
            .fetchOne()
            ?.let { recipient.readAt = it.readAtUtc?.toInstant() }
        recipient.updatedAt = now.toInstant()
        return recipient
    }

    override fun saveAll(recipients: Iterable<NotificationRecipient>): List<NotificationRecipient> = recipients.map(::save)

    override fun findById(id: UUID): Optional<NotificationRecipient> =
        Optional.ofNullable(fetchRecipients(NOTIFICATION_RECIPIENTS.ID.eq(id)).firstOrNull())

    override fun findAllByNotificationIdOrderByCreatedAtAsc(notificationId: UUID): List<NotificationRecipient> =
        fetchRecipients(NOTIFICATION_RECIPIENTS.NOTIFICATION_ID.eq(notificationId), null, NOTIFICATION_RECIPIENTS.CREATED_AT_UTC.asc())

    override fun findPageByUserIdAndTypesAndCursor(
        userId: UUID,
        types: Collection<NotificationType>,
        cursor: NotificationCursor?,
        pageable: Pageable,
    ): List<NotificationRecipient> {
        val visibleNotificationsOfTypes =
            NOTIFICATION_RECIPIENTS.USER_ID.eq(userId)
                .and(NOTIFICATIONS.TYPE.`in`(types))
                .and(actorNotBannedByRecipient())
        return fetchRecipients(
            cursor?.let { visibleNotificationsOfTypes.and(afterCursor(it)) } ?: visibleNotificationsOfTypes,
            pageable.pageSize,
            NOTIFICATION_RECIPIENTS.CREATED_AT_UTC.desc(),
            NOTIFICATION_RECIPIENTS.ID.desc(),
        )
    }

    override fun findAllByRecipientUserIdAndNotificationIdInAndReadAtIsNull(
        userId: UUID,
        notificationIds: Collection<UUID>,
    ): List<NotificationRecipient> =
        if (notificationIds.isEmpty()) {
            emptyList()
        } else {
            fetchRecipients(lockedUnreadRecipients(userId, NOTIFICATION_RECIPIENTS.NOTIFICATION_ID.`in`(notificationIds)))
        }

    // 연쇄 삭제와 읽음 처리가 서로 다른 순서로 수신자 행을 잠그면 교착하므로 모두 ID 순으로 먼저 잠근다.
    private fun lockedUnreadRecipients(
        userId: UUID,
        condition: Condition = DSL.noCondition(),
    ): Condition =
        NOTIFICATION_RECIPIENTS.ID.`in`(
            DSL.select(NOTIFICATION_RECIPIENTS.ID)
                .from(NOTIFICATION_RECIPIENTS)
                .where(NOTIFICATION_RECIPIENTS.USER_ID.eq(userId))
                .and(NOTIFICATION_RECIPIENTS.READ_AT_UTC.isNull())
                .and(condition)
                .orderBy(NOTIFICATION_RECIPIENTS.ID.asc())
                .forUpdate(),
        )

    override fun findUnreadRecipientUserIdsByTargetsForUpdate(
        targetType: NotificationTargetType,
        targetIds: Collection<UUID>,
    ): Set<UUID> =
        // 차단한 사람의 알림도 읽음 처리와 함께 잠그되, 안 읽은 수가 줄어드는 사용자만 반환한다.
        dsl.select(DSL.`when`(isUnread(), NOTIFICATION_RECIPIENTS.USER_ID))
            .from(NOTIFICATION_RECIPIENTS)
            .where(NOTIFICATION_RECIPIENTS.NOTIFICATION_ID.`in`(notificationIdsByTargets(targetType, targetIds)))
            .orderBy(NOTIFICATION_RECIPIENTS.ID.asc())
            .forUpdate()
            .fetch()
            .mapNotNullTo(mutableSetOf()) { it.value1() }

    override fun countByRecipientUserIdAndReadAtIsNull(userId: UUID): Long =
        dsl.fetchCount(NOTIFICATION_RECIPIENTS, isUnreadBy(listOf(userId))).toLong()

    override fun countUnreadByUserIds(userIds: Collection<UUID>): Map<UUID, Long> {
        if (userIds.isEmpty()) return emptyMap()

        val unreadCountByUserId =
            dsl.select(NOTIFICATION_RECIPIENTS.USER_ID, count())
                .from(NOTIFICATION_RECIPIENTS)
                .where(isUnreadBy(userIds))
                .groupBy(NOTIFICATION_RECIPIENTS.USER_ID)
                .fetch()
                .associate { requireNotNull(it.value1()) to it.value2().toLong() }
        return userIds.associateWith { unreadCountByUserId[it] ?: 0L }
    }

    private fun isUnreadBy(userIds: Collection<UUID>): Condition = NOTIFICATION_RECIPIENTS.USER_ID.`in`(userIds).and(isUnread())

    private fun isUnread(): Condition = NOTIFICATION_RECIPIENTS.READ_AT_UTC.isNull().and(actorNotBannedByRecipient())

    override fun markAllAsReadByUserId(
        userId: UUID,
        readAt: Instant,
    ): Int {
        val readAtUtc = readAt.atOffset(ZoneOffset.UTC)
        return dsl.update(NOTIFICATION_RECIPIENTS)
            .set(NOTIFICATION_RECIPIENTS.READ_AT_UTC, readAtUtc)
            .set(NOTIFICATION_RECIPIENTS.UPDATED_AT_UTC, readAtUtc)
            .where(lockedUnreadRecipients(userId))
            .execute()
    }

    private fun actorNotBannedByRecipient(): Condition {
        val actor = NOTIFICATION_ARGUMENTS.`as`("actor")
        val ban = USER_BANS.`as`("ban")
        // 받는 사람 조건을 WHERE로 옮기면 PostgreSQL이 anti join으로 풀어, 재사용하는 실행 계획에서 목록 조회가 수십 초까지 느려진다.
        return DSL.notExists(
            DSL.selectOne()
                .from(actor)
                .join(ban)
                .on(ban.BANNED_USER_ID.eq(actor.TARGET_ID).and(ban.USER_ID.eq(NOTIFICATION_RECIPIENTS.USER_ID)))
                .where(actor.NOTIFICATION_ID.eq(NOTIFICATION_RECIPIENTS.NOTIFICATION_ID))
                .and(actor.TARGET_TYPE.eq(NotificationTargetType.USER)),
        )
    }

    private fun afterCursor(cursor: NotificationCursor): Condition {
        val cursorCreatedAt = cursor.createdAt.atOffset(ZoneOffset.UTC)
        return NOTIFICATION_RECIPIENTS.CREATED_AT_UTC.lt(cursorCreatedAt)
            .or(NOTIFICATION_RECIPIENTS.CREATED_AT_UTC.eq(cursorCreatedAt).and(NOTIFICATION_RECIPIENTS.ID.lt(cursor.id)))
    }

    private fun fetchRecipients(
        condition: Condition,
        limit: Int? = null,
        vararg orderBy: org.jooq.SortField<*>,
    ): List<NotificationRecipient> {
        val query =
            dsl.select(*NOTIFICATION_RECIPIENTS.fields(), *NOTIFICATIONS.fields())
                .from(NOTIFICATION_RECIPIENTS)
                .join(NOTIFICATIONS)
                .on(NOTIFICATION_RECIPIENTS.NOTIFICATION_ID.eq(NOTIFICATIONS.ID))
                .where(condition)
                .orderBy(orderBy.asList())
        return (limit?.let(query::limit) ?: query).fetch().map(::toRecipient)
    }

    private fun toRecipient(record: Record): NotificationRecipient {
        val recipient = record.into(NOTIFICATION_RECIPIENTS)
        return NotificationRecipient(
            notification = record.into(NOTIFICATIONS).toNotification(),
            recipientUser = userReference(requireNotNull(recipient.userId)),
            readAt = recipient.readAtUtc?.toInstant(),
        ).apply {
            id = requireNotNull(recipient.id)
            createdAt = requireNotNull(recipient.createdAtUtc).toInstant()
            updatedAt = requireNotNull(recipient.updatedAtUtc).toInstant()
        }
    }

    private fun NotificationsRecord.toNotification(): Notification =
        Notification(requireNotNull(type)).apply {
            id = requireNotNull(this@toNotification.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private fun userReference(userId: UUID): User = User("", "", OAuthProvider.GOOGLE, "", UserRole.USER, "").apply { id = userId }
}
