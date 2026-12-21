package com.techtaurant.mainserver.notification.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import java.util.UUID;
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
public class NotificationArgument extends EntityBase {
    @NonNull
    private Notification notification;

    @NonNull
    private NotificationTargetType targetType;

    @NonNull
    private UUID targetId;
}
