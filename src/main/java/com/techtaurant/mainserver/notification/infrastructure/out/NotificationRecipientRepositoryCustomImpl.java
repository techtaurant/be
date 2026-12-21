package com.techtaurant.mainserver.notification.infrastructure.out;

import static com.techtaurant.mainserver.common.util.RequiredValue.requireNotNull;
import static com.techtaurant.mainserver.jooq.tables.NotificationRecipients.NOTIFICATION_RECIPIENTS;
import static com.techtaurant.mainserver.jooq.tables.Notifications.NOTIFICATIONS;

import com.techtaurant.mainserver.jooq.tables.records.NotificationRecipientsRecord;
import com.techtaurant.mainserver.jooq.tables.records.NotificationsRecord;
import com.techtaurant.mainserver.notification.entity.Notification;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.security.enums.OAuthProvider;
import com.techtaurant.mainserver.user.entity.User;
import com.techtaurant.mainserver.user.enums.UserRole;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.ResultQuery;
import org.jooq.SortField;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class NotificationRecipientRepositoryCustomImpl implements NotificationRecipientRepository {
    private final DSLContext dsl;

    @Override
    public NotificationRecipient save(NotificationRecipient recipient) {
        UUID id = requireNotNull(recipient.getId());
        OffsetDateTime now = Instant.now().truncatedTo(ChronoUnit.MICROS).atOffset(ZoneOffset.UTC);
        Instant readAt = recipient.getReadAt();
        OffsetDateTime readAtUtc = readAt == null ? null : readAt.atOffset(ZoneOffset.UTC);
        dsl.update(NOTIFICATION_RECIPIENTS)
                .set(NOTIFICATION_RECIPIENTS.READ_AT_UTC, readAtUtc)
                .set(NOTIFICATION_RECIPIENTS.UPDATED_AT_UTC, now)
                .where(NOTIFICATION_RECIPIENTS.ID.eq(id))
                .execute();
        recipient.setUpdatedAt(now.toInstant());
        return recipient;
    }

    @Override
    public List<NotificationRecipient> saveAll(Iterable<NotificationRecipient> recipients) {
        List<NotificationRecipient> savedRecipients = new ArrayList<>();
        for (NotificationRecipient recipient : recipients) {
            savedRecipients.add(save(recipient));
        }
        return savedRecipients;
    }

    @Override
    public Optional<NotificationRecipient> findById(UUID id) {
        List<NotificationRecipient> recipients = fetchRecipients(NOTIFICATION_RECIPIENTS.ID.eq(id));
        return Optional.ofNullable(recipients.isEmpty() ? null : recipients.get(0));
    }

    @Override
    public List<NotificationRecipient> findAllByNotificationIdOrderByCreatedAtAsc(UUID notificationId) {
        return fetchRecipients(
                NOTIFICATION_RECIPIENTS.NOTIFICATION_ID.eq(notificationId),
                null,
                NOTIFICATION_RECIPIENTS.CREATED_AT_UTC.asc());
    }

    @Override
    public List<NotificationRecipient> findAllByRecipientUserIdOrderByCreatedAtDescIdDesc(
            UUID userId, Pageable pageable) {
        return fetchRecipients(
                NOTIFICATION_RECIPIENTS.USER_ID.eq(userId),
                pageable.getPageSize(),
                NOTIFICATION_RECIPIENTS.CREATED_AT_UTC.desc(),
                NOTIFICATION_RECIPIENTS.ID.desc());
    }

    @Override
    public List<NotificationRecipient> findPageByUserIdAndCursor(
            UUID userId, Instant cursorCreatedAt, UUID cursorId, Pageable pageable) {
        OffsetDateTime cursor = cursorCreatedAt.atOffset(ZoneOffset.UTC);
        Condition afterCursor = NOTIFICATION_RECIPIENTS
                .CREATED_AT_UTC
                .lt(cursor)
                .or(NOTIFICATION_RECIPIENTS.CREATED_AT_UTC.eq(cursor).and(NOTIFICATION_RECIPIENTS.ID.lt(cursorId)));
        return fetchRecipients(
                NOTIFICATION_RECIPIENTS.USER_ID.eq(userId).and(afterCursor),
                pageable.getPageSize(),
                NOTIFICATION_RECIPIENTS.CREATED_AT_UTC.desc(),
                NOTIFICATION_RECIPIENTS.ID.desc());
    }

    @Override
    public List<NotificationRecipient> findAllByRecipientUserIdAndNotificationIdInAndReadAtIsNull(
            UUID userId, Collection<UUID> notificationIds) {
        if (notificationIds.isEmpty()) {
            return Collections.emptyList();
        } else {
            return fetchRecipients(NOTIFICATION_RECIPIENTS
                    .USER_ID
                    .eq(userId)
                    .and(NOTIFICATION_RECIPIENTS.NOTIFICATION_ID.in(notificationIds))
                    .and(NOTIFICATION_RECIPIENTS.READ_AT_UTC.isNull()));
        }
    }

    @Override
    public long countByRecipientUserIdAndReadAtIsNull(UUID userId) {
        return dsl.fetchCount(
                NOTIFICATION_RECIPIENTS,
                NOTIFICATION_RECIPIENTS.USER_ID.eq(userId).and(NOTIFICATION_RECIPIENTS.READ_AT_UTC.isNull()));
    }

    private List<NotificationRecipient> fetchRecipients(Condition condition, Integer limit, SortField<?>... orderBy) {
        var query = dsl.select(NOTIFICATION_RECIPIENTS.asterisk(), NOTIFICATIONS.asterisk())
                .from(NOTIFICATION_RECIPIENTS)
                .join(NOTIFICATIONS)
                .on(NOTIFICATION_RECIPIENTS.NOTIFICATION_ID.eq(NOTIFICATIONS.ID))
                .where(condition)
                .orderBy(Arrays.asList(orderBy));
        ResultQuery<Record> limitedQuery = limit != null ? query.limit(limit) : query;
        return limitedQuery.fetch().map(this::toRecipient);
    }

    /**
     * limit을 기본값(null)으로, 정렬 조건 없이 {@link #fetchRecipients(Condition, Integer, SortField[])}를 수행합니다.
     */
    private List<NotificationRecipient> fetchRecipients(Condition condition) {
        return fetchRecipients(condition, null);
    }

    private NotificationRecipient toRecipient(Record record) {
        NotificationRecipientsRecord recipient = record.into(NOTIFICATION_RECIPIENTS);
        OffsetDateTime readAtUtc = recipient.getReadAtUtc();
        NotificationRecipient notificationRecipient = NotificationRecipient.builder()
                .notification(toNotification(record.into(NOTIFICATIONS)))
                .recipientUser(userReference(requireNotNull(recipient.getUserId())))
                .readAt(readAtUtc == null ? null : readAtUtc.toInstant())
                .build();
        notificationRecipient.setId(requireNotNull(recipient.getId()));
        notificationRecipient.setCreatedAt(
                requireNotNull(recipient.getCreatedAtUtc()).toInstant());
        notificationRecipient.setUpdatedAt(
                requireNotNull(recipient.getUpdatedAtUtc()).toInstant());
        return notificationRecipient;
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

    private User userReference(UUID userId) {
        User user = User.builder()
                .name("")
                .email("")
                .provider(OAuthProvider.GOOGLE)
                .identifier("")
                .role(UserRole.USER)
                .profileImageUrl("")
                .build();
        user.setId(userId);
        return user;
    }
}
