package com.techtaurant.mainserver.organization.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import java.util.UUID

fun OrganizationRepository.getOrganization(organizationId: UUID): Organization =
    findById(organizationId).orElseThrow { ApiException(OrganizationStatus.ORGANIZATION_NOT_FOUND) }

fun OrganizationRepository.getOrganizationForUpdate(organizationId: UUID): Organization =
    findByIdForUpdate(organizationId).orElseThrow { ApiException(OrganizationStatus.ORGANIZATION_NOT_FOUND) }

fun OrganizationMemberRepository.validateAdmin(
    organizationId: UUID,
    userId: UUID,
) {
    val requester = findByOrganizationIdAndUserId(organizationId, userId)
    if (requester?.role != OrganizationRole.ADMIN) {
        throw ApiException(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED)
    }
}

fun OrganizationMemberRepository.validateMember(
    organizationId: UUID,
    userId: UUID,
) {
    if (findByOrganizationIdAndUserId(organizationId, userId) == null) {
        throw ApiException(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED)
    }
}
