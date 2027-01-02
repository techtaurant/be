package com.techtaurant.mainserver.notification.application

import java.util.UUID

data class NotificationUnreadCountChangedEvent(val recipientUserIds: Set<UUID>)
