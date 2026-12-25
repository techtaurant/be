package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.organization.entity.Organization
import java.util.Optional
import java.util.UUID

interface OrganizationRepository {
    fun save(organization: Organization): Organization

    fun findById(id: UUID): Optional<Organization>

    fun findByIdForUpdate(id: UUID): Optional<Organization>

    fun findAllByIdIn(ids: Collection<UUID>): List<Organization>

    // 이름 유니크 인덱스(lower(name))와 같은 기준으로 대소문자를 무시하고 비교한다. 앞뒤 공백 정리는 호출하는 쪽이 한다.
    fun existsByNameIgnoreCase(
        name: String,
        excludeOrganizationId: UUID?,
    ): Boolean
}
