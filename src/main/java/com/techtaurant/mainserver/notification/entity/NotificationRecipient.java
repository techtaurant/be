package com.techtaurant.mainserver.notification.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.user.entity.User;
import java.time.Instant;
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
public class NotificationRecipient extends EntityBase {
    @NonNull
    private Notification notification;

    @NonNull
    private User recipientUser;

    private Instant readAt;

    public void markAsRead(Instant readAt) {
        if (this.readAt == null) {
            this.readAt = readAt;
        }
    }
}
