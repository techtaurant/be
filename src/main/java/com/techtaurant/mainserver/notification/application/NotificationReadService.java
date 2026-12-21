package com.techtaurant.mainserver.notification.application;

import com.techtaurant.mainserver.common.dto.CursorPageResponse;
import com.techtaurant.mainserver.notification.dto.NotificationCursor;
import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse;
import com.techtaurant.mainserver.notification.dto.NotificationUnreadCountResponse;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.entity.NotificationRecipient;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationArgumentRepository;
import com.techtaurant.mainserver.notification.infrastructure.out.NotificationRecipientRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationReadService {
    private final NotificationRecipientRepository notificationRecipientRepository;
    private final NotificationArgumentRepository notificationArgumentRepository;

    private final Map<NotificationType, NotificationListItemRenderStrategy> notificationListItemRenderStrategyByType;

    public NotificationReadService(
            NotificationRecipientRepository notificationRecipientRepository,
            NotificationArgumentRepository notificationArgumentRepository,
            List<NotificationListItemRenderStrategy> notificationListItemRenderStrategies) {
        this.notificationRecipientRepository = notificationRecipientRepository;
        this.notificationArgumentRepository = notificationArgumentRepository;
        this.notificationListItemRenderStrategyByType =
                createNotificationListItemRenderStrategyByType(notificationListItemRenderStrategies);
    }

    @Transactional(readOnly = true)
    public CursorPageResponse<NotificationListItemResponse> getMyNotifications(UUID userId, String cursor, int size) {
        NotificationCursor notificationCursor = cursor == null ? null : NotificationCursor.decode(cursor);

        if (cursor != null && notificationCursor == null) {
            return CursorPageResponse.<NotificationListItemResponse>builder()
                    .content(Collections.emptyList())
                    .nextCursor(null)
                    .hasNext(false)
                    .size(0)
                    .build();
        }

        List<NotificationRecipient> recipients;
        if (notificationCursor == null) {
            recipients = notificationRecipientRepository.findAllByRecipientUserIdOrderByCreatedAtDescIdDesc(
                    userId, PageRequest.of(0, size + 1));
        } else {
            recipients = notificationRecipientRepository.findPageByUserIdAndCursor(
                    userId, notificationCursor.getCreatedAt(), notificationCursor.getId(), PageRequest.of(0, size + 1));
        }

        boolean hasNext = recipients.size() > size;
        List<NotificationRecipient> content = recipients.stream().limit(size).toList();
        String nextCursor;
        if (hasNext && !content.isEmpty()) {
            nextCursor =
                    NotificationCursor.from(content.get(content.size() - 1)).encode();
        } else {
            nextCursor = null;
        }

        return CursorPageResponse.<NotificationListItemResponse>builder()
                .content(buildNotificationListItems(content))
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .size(content.size())
                .build();
    }

    @Transactional(readOnly = true)
    public NotificationUnreadCountResponse getMyUnreadNotificationCount(UUID userId) {
        return NotificationUnreadCountResponse.builder()
                .unreadCount(notificationRecipientRepository.countByRecipientUserIdAndReadAtIsNull(userId))
                .build();
    }

    @Transactional
    public List<NotificationListItemResponse> markNotificationsRead(UUID userId, List<UUID> notificationIds) {
        List<UUID> distinctNotificationIds = new ArrayList<>(new LinkedHashSet<>(notificationIds));
        if (distinctNotificationIds.isEmpty()) {
            return Collections.emptyList();
        }

        List<NotificationRecipient> unreadRecipients =
                notificationRecipientRepository.findAllByRecipientUserIdAndNotificationIdInAndReadAtIsNull(
                        userId, distinctNotificationIds);

        if (unreadRecipients.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, NotificationRecipient> unreadRecipientsByNotificationId = new LinkedHashMap<>();
        for (NotificationRecipient recipient : unreadRecipients) {
            unreadRecipientsByNotificationId.put(
                    Objects.requireNonNull(recipient.getNotification().getId()), recipient);
        }
        List<NotificationRecipient> updatedRecipients = distinctNotificationIds.stream()
                .map(unreadRecipientsByNotificationId::get)
                .filter(Objects::nonNull)
                .toList();
        Instant readAt = Instant.now();
        for (NotificationRecipient recipient : updatedRecipients) {
            recipient.markAsRead(readAt);
        }
        notificationRecipientRepository.saveAll(updatedRecipients);

        return buildNotificationListItems(updatedRecipients);
    }

    private List<NotificationListItemResponse> buildNotificationListItems(List<NotificationRecipient> recipients) {
        if (recipients.isEmpty()) {
            return Collections.emptyList();
        }

        List<UUID> notificationIds = recipients.stream()
                .map(recipient ->
                        Objects.requireNonNull(recipient.getNotification().getId()))
                .toList();
        Map<UUID, List<NotificationArgument>> argumentsByNotificationId =
                notificationArgumentRepository.findAllByNotificationIdInOrderByCreatedAtAsc(notificationIds).stream()
                        .collect(Collectors.groupingBy(
                                argument -> Objects.requireNonNull(
                                        argument.getNotification().getId()),
                                LinkedHashMap::new,
                                Collectors.toList()));
        Map<NotificationType, List<NotificationRecipient>> recipientsByNotificationType = recipients.stream()
                .collect(Collectors.groupingBy(
                        recipient -> recipient.getNotification().getType(), LinkedHashMap::new, Collectors.toList()));
        Map<UUID, NotificationListItemResponse> listItemsByNotificationId = new LinkedHashMap<>();
        for (Map.Entry<NotificationType, List<NotificationRecipient>> recipientsByTypeEntry :
                recipientsByNotificationType.entrySet()) {
            NotificationType type = recipientsByTypeEntry.getKey();
            List<NotificationRecipient> recipientsByType = recipientsByTypeEntry.getValue();
            NotificationListItemRenderStrategy renderStrategy = selectNotificationListItemRenderStrategy(type);
            List<NotificationListItemRenderCommand> commands = recipientsByType.stream()
                    .map(recipient -> {
                        UUID notificationId = Objects.requireNonNull(
                                recipient.getNotification().getId());
                        List<NotificationArgument> arguments = argumentsByNotificationId.get(notificationId);
                        return NotificationListItemRenderCommand.builder()
                                .recipient(recipient)
                                .arguments(arguments != null ? arguments : Collections.emptyList())
                                .build();
                    })
                    .toList();
            listItemsByNotificationId.putAll(renderStrategy.render(commands));
        }

        return recipients.stream()
                .map(recipient -> listItemsByNotificationId.get(
                        Objects.requireNonNull(recipient.getNotification().getId())))
                .filter(Objects::nonNull)
                .toList();
    }

    private Map<NotificationType, NotificationListItemRenderStrategy> createNotificationListItemRenderStrategyByType(
            List<NotificationListItemRenderStrategy> strategies) {
        Map<NotificationType, List<NotificationListItemRenderStrategy>> strategiesByType = strategies.stream()
                .collect(Collectors.groupingBy(
                        NotificationListItemRenderStrategy::getType, LinkedHashMap::new, Collectors.toList()));
        List<NotificationType> duplicatedTypes = strategiesByType.entrySet().stream()
                .filter(strategyGroupEntry -> strategyGroupEntry.getValue().size() > 1)
                .map(Map.Entry::getKey)
                .toList();
        if (!duplicatedTypes.isEmpty()) {
            throw new IllegalArgumentException("알림 목록 아이템 렌더 전략이 중복 등록되었습니다: "
                    + duplicatedTypes.stream().map(Object::toString).collect(Collectors.joining(", ")));
        }

        List<NotificationType> missingTypes = Arrays.stream(NotificationType.values())
                .filter(type -> !strategiesByType.containsKey(type))
                .toList();
        if (!missingTypes.isEmpty()) {
            throw new IllegalArgumentException("알림 목록 아이템 렌더 전략이 누락되었습니다: "
                    + missingTypes.stream().map(Object::toString).collect(Collectors.joining(", ")));
        }

        Map<NotificationType, NotificationListItemRenderStrategy> strategyByType = new LinkedHashMap<>();
        for (Map.Entry<NotificationType, List<NotificationListItemRenderStrategy>> strategyGroupEntry :
                strategiesByType.entrySet()) {
            List<NotificationListItemRenderStrategy> strategyGroup = strategyGroupEntry.getValue();
            if (strategyGroup.isEmpty()) {
                throw new NoSuchElementException("List is empty.");
            }
            if (strategyGroup.size() > 1) {
                throw new IllegalArgumentException("List has more than one element.");
            }
            strategyByType.put(strategyGroupEntry.getKey(), strategyGroup.get(0));
        }
        return strategyByType;
    }

    private NotificationListItemRenderStrategy selectNotificationListItemRenderStrategy(NotificationType type) {
        NotificationListItemRenderStrategy renderStrategy = notificationListItemRenderStrategyByType.get(type);
        if (renderStrategy == null) {
            throw new NoSuchElementException("Key " + type + " is missing in the map.");
        }
        return renderStrategy;
    }
}
