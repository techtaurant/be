package com.techtaurant.mainserver.notification.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Notification extends EntityBase {
    @NonNull
    private NotificationType type;

    @Builder.Default
    @NonNull
    private List<NotificationArgument> arguments = new ArrayList<>();

    @Builder.Default
    @NonNull
    private List<NotificationRecipient> recipients = new ArrayList<>();

    public void addArgument(NotificationArgument argument) {
        arguments.add(argument);
    }

    public void addRecipient(NotificationRecipient recipient) {
        recipients.add(recipient);
    }
}
