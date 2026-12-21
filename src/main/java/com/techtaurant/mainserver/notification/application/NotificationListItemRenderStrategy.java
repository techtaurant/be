package com.techtaurant.mainserver.notification.application;

import com.techtaurant.mainserver.notification.dto.NotificationListItemResponse;
import com.techtaurant.mainserver.notification.entity.NotificationArgument;
import com.techtaurant.mainserver.notification.enums.NotificationTargetType;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface NotificationListItemRenderStrategy {
    NotificationType getType();

    Map<UUID, NotificationListItemResponse> render(List<NotificationListItemRenderCommand> commands);

    static UUID findTargetId(List<NotificationArgument> arguments, NotificationTargetType targetType) {
        for (NotificationArgument argument : arguments) {
            if (argument.getTargetType() == targetType) {
                return argument.getTargetId();
            }
        }
        return null;
    }
}
