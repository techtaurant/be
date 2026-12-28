package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import org.springframework.stereotype.Component
import java.util.UUID

@Component
internal class OrganizationNotificationTargetLoadStrategy(
    private val organizationRepository: OrganizationRepository,
) : NotificationTargetLoadStrategy<Organization> {
    override val key: NotificationTargetKey<Organization> = NotificationTargetKeys.ORGANIZATION

    override val targetNotFoundStatus: StatusIfs = OrganizationStatus.ORGANIZATION_NOT_FOUND

    override fun load(targetIds: Collection<UUID>): Map<UUID, Organization> {
        if (targetIds.isEmpty()) {
            return emptyMap()
        }

        return organizationRepository.findAllByIdIn(targetIds.distinct()).associateBy { it.id!! }
    }
}
