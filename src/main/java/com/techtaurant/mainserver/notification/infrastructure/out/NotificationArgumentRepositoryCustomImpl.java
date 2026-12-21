package com.techtaurant.mainserver.notification.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.NotificationArguments.NOTIFICATION_ARGUMENTS;
import static com.techtaurant.mainserver.jooq.tables.Notifications.NOTIFICATIONS;

import com.techtaurant.mainserver.jooq.tables.records.NotificationArgumentsRecord;
import com.techtaurant.mainserver.jooq.tables.records.NotificationsRecord;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class NotificationArgumentRepositoryCustomImpl implements NotificationArgumentRepository {
    private final DSLContext dsl;

    @Override
    public List<NotificationArgument> findAllByNotificationIdOrderByCreatedAtAsc(UUID notificationId) {
        return fetchArguments(NOTIFICATION_ARGUMENTS.NOTIFICATION_ID.eq(notificationId));
    }

    @Override
    public List<NotificationArgument> findAllByNotificationIdInOrderByCreatedAtAsc(Collection<UUID> notificationIds) {
        return notificationIds.isEmpty()
                ? Collections.emptyList()
                : fetchArguments(NOTIFICATION_ARGUMENTS.NOTIFICATION_ID.in(notificationIds));
    }

    private List<NotificationArgument> fetchArguments(Condition condition) {
        return dsl.select(NOTIFICATION_ARGUMENTS.asterisk(), NOTIFICATIONS.asterisk())
                .from(NOTIFICATION_ARGUMENTS)
                .join(NOTIFICATIONS)
                .on(NOTIFICATION_ARGUMENTS.NOTIFICATION_ID.eq(NOTIFICATIONS.ID))
                .where(condition)
                .orderBy(NOTIFICATION_ARGUMENTS.CREATED_AT_UTC.asc())
                .fetch()
                .map(this::toArgument);
    }

    private NotificationArgument toArgument(Record record) {
        NotificationArgumentsRecord argumentRecord = record.into(NOTIFICATION_ARGUMENTS);
        NotificationArgument argument = NotificationArgument.builder()
                .notification(toNotification(record.into(NOTIFICATIONS)))
                .targetType(NotificationTargetType.valueOf(
                        requireNotNull(argumentRecord.getTargetType()).toString()))
                .targetId(requireNotNull(argumentRecord.getTargetId()))
                .build();
        argument.setId(requireNotNull(argumentRecord.getId()));
        argument.setCreatedAt(requireNotNull(argumentRecord.getCreatedAtUtc()).toInstant());
        argument.setUpdatedAt(requireNotNull(argumentRecord.getUpdatedAtUtc()).toInstant());
        return argument;
    }

    private Notification toNotification(NotificationsRecord notificationsRecord) {
        Notification notification = Notification.builder()
                .type(NotificationType.valueOf(
                        requireNotNull(notificationsRecord.getType()).toString()))
                .build();
        notification.setId(requireNotNull(notificationsRecord.getId()));
        notification.setCreatedAt(
                requireNotNull(notificationsRecord.getCreatedAtUtc()).toInstant());
        notification.setUpdatedAt(
                requireNotNull(notificationsRecord.getUpdatedAtUtc()).toInstant());
        return notification;
    }
}
