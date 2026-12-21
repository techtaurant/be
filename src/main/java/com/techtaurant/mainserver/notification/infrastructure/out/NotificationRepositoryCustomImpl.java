package com.techtaurant.mainserver.notification.infrastructure.out;

import static com.techtaurant.mainserver.common.jooq.PostgresEnumValue.postgresEnumValue;
import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.NotificationArguments.NOTIFICATION_ARGUMENTS;
import static com.techtaurant.mainserver.jooq.tables.NotificationRecipients.NOTIFICATION_RECIPIENTS;
import static com.techtaurant.mainserver.jooq.tables.Notifications.NOTIFICATIONS;

import com.github.f4b6a3.uuid.UuidCreator;
import com.techtaurant.mainserver.jooq.tables.NotificationArguments;
import com.techtaurant.mainserver.jooq.tables.records.NotificationsRecord;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class NotificationRepositoryCustomImpl implements NotificationRepository {
    private final DSLContext dsl;

    @Override
    public Notification save(Notification notification) {
        UUID id = notification.getId();
        if (id == null) {
            id = UuidCreator.getTimeOrderedEpoch();
            notification.setId(id);
        }
        OffsetDateTime now = Instant.now().atOffset(ZoneOffset.UTC);
        dsl.insertInto(NOTIFICATIONS)
                .set(NOTIFICATIONS.ID, id)
                .set(NOTIFICATIONS.TYPE, postgresEnumValue("notification_type", notification.getType()))
                .set(NOTIFICATIONS.CREATED_AT_UTC, notification.getCreatedAt().atOffset(ZoneOffset.UTC))
                .set(NOTIFICATIONS.UPDATED_AT_UTC, now)
                .onConflict(NOTIFICATIONS.ID)
                .doUpdate()
                .set(NOTIFICATIONS.TYPE, postgresEnumValue("notification_type", notification.getType()))
                .set(NOTIFICATIONS.UPDATED_AT_UTC, now)
                .execute();
        for (NotificationArgument argument : notification.getArguments()) {
            UUID argumentId = argument.getId();
            if (argumentId == null) {
                argumentId = UuidCreator.getTimeOrderedEpoch();
                argument.setId(argumentId);
            }
            dsl.insertInto(NOTIFICATION_ARGUMENTS)
                    .set(NOTIFICATION_ARGUMENTS.ID, argumentId)
                    .set(NOTIFICATION_ARGUMENTS.NOTIFICATION_ID, id)
                    .set(
                            NOTIFICATION_ARGUMENTS.TARGET_TYPE,
                            postgresEnumValue("notification_target_type", argument.getTargetType()))
                    .set(NOTIFICATION_ARGUMENTS.TARGET_ID, argument.getTargetId())
                    .set(
                            NOTIFICATION_ARGUMENTS.CREATED_AT_UTC,
                            argument.getCreatedAt().atOffset(ZoneOffset.UTC))
                    .set(NOTIFICATION_ARGUMENTS.UPDATED_AT_UTC, now)
                    .onConflict(NOTIFICATION_ARGUMENTS.ID)
                    .doUpdate()
                    .set(
                            NOTIFICATION_ARGUMENTS.TARGET_TYPE,
                            postgresEnumValue("notification_target_type", argument.getTargetType()))
                    .set(NOTIFICATION_ARGUMENTS.TARGET_ID, argument.getTargetId())
                    .set(NOTIFICATION_ARGUMENTS.UPDATED_AT_UTC, now)
                    .execute();
            argument.setUpdatedAt(now.toInstant());
        }
        for (NotificationRecipient recipient : notification.getRecipients()) {
            UUID recipientId = recipient.getId();
            if (recipientId == null) {
                recipientId = UuidCreator.getTimeOrderedEpoch();
                recipient.setId(recipientId);
            }
            Instant readAt = recipient.getReadAt();
            OffsetDateTime readAtUtc = readAt == null ? null : readAt.atOffset(ZoneOffset.UTC);
            dsl.insertInto(NOTIFICATION_RECIPIENTS)
                    .set(NOTIFICATION_RECIPIENTS.ID, recipientId)
                    .set(NOTIFICATION_RECIPIENTS.NOTIFICATION_ID, id)
                    .set(
                            NOTIFICATION_RECIPIENTS.USER_ID,
                            requireNotNull(recipient.getRecipientUser().getId()))
                    .set(NOTIFICATION_RECIPIENTS.READ_AT_UTC, readAtUtc)
                    .set(
                            NOTIFICATION_RECIPIENTS.CREATED_AT_UTC,
                            recipient.getCreatedAt().atOffset(ZoneOffset.UTC))
                    .set(NOTIFICATION_RECIPIENTS.UPDATED_AT_UTC, now)
                    .onConflict(NOTIFICATION_RECIPIENTS.ID)
                    .doUpdate()
                    .set(NOTIFICATION_RECIPIENTS.READ_AT_UTC, readAtUtc)
                    .set(NOTIFICATION_RECIPIENTS.UPDATED_AT_UTC, now)
                    .execute();
            recipient.setUpdatedAt(now.toInstant());
        }
        notification.setUpdatedAt(now.toInstant());
        return notification;
    }

    @Override
    public void deleteAll(Iterable<Notification> notifications) {
        List<UUID> ids = new ArrayList<>();
        for (Notification notification : notifications) {
            UUID id = notification.getId();
            if (id != null) {
                ids.add(id);
            }
        }
        if (!ids.isEmpty()) {
            dsl.deleteFrom(NOTIFICATIONS).where(NOTIFICATIONS.ID.in(ids)).execute();
        }
    }

    @Override
    public List<Notification> findAll() {
        return dsl.selectFrom(NOTIFICATIONS).fetch().map(this::toNotification);
    }

    @Override
    public Optional<Notification> findById(UUID id) {
        NotificationsRecord notificationsRecord =
                dsl.selectFrom(NOTIFICATIONS).where(NOTIFICATIONS.ID.eq(id)).fetchOne();
        return Optional.ofNullable(notificationsRecord == null ? null : toNotification(notificationsRecord));
    }

    @Override
    public List<Notification> findAllByTypeAndActorAndTarget(
            NotificationType type,
            UUID actorUserId,
            NotificationTargetType targetType,
            UUID targetId,
            NotificationTargetType actorTargetType) {
        NotificationArguments actor = NOTIFICATION_ARGUMENTS.as("actor");
        NotificationArguments target = NOTIFICATION_ARGUMENTS.as("target");

        return dsl.selectDistinct(Arrays.asList(NOTIFICATIONS.fields()))
                .from(NOTIFICATIONS)
                .join(actor)
                .on(actor.NOTIFICATION_ID.eq(NOTIFICATIONS.ID))
                .join(target)
                .on(target.NOTIFICATION_ID.eq(NOTIFICATIONS.ID))
                .where(NOTIFICATIONS
                        .TYPE
                        .cast(String.class)
                        .eq(type.name())
                        .and(actor.TARGET_TYPE.cast(String.class).eq(actorTargetType.name()))
                        .and(actor.TARGET_ID.eq(actorUserId))
                        .and(target.TARGET_TYPE.cast(String.class).eq(targetType.name()))
                        .and(target.TARGET_ID.eq(targetId)))
                .fetch()
                .map(record -> toNotification(record.into(NOTIFICATIONS)));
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
