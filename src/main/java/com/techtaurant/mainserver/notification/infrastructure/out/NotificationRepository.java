package com.techtaurant.mainserver.notification.infrastructure.out;

import com.techtaurant.mainserver.notification.entity.Notification;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface NotificationRepository extends Repository<Notification, UUID>, NotificationRepositoryCustom {
    @Override
    Notification save(Notification notification);

    @Override
    void deleteAll(Iterable<Notification> notifications);

    @Override
    List<Notification> findAll();

    @Override
    Optional<Notification> findById(UUID id);
}
