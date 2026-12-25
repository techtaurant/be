package com.techtaurant.mainserver.organization.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.Organizations.Companion.ORGANIZATIONS
import com.techtaurant.mainserver.jooq.tables.records.OrganizationsRecord
import com.techtaurant.mainserver.organization.entity.Organization
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID

@Repository
class OrganizationJooqRepository(
    private val dsl: DSLContext,
) : OrganizationRepository {
    override fun save(organization: Organization): Organization {
        val id = organization.id ?: UuidCreator.getTimeOrderedEpoch().also { organization.id = it }
        val now = Instant.now()
        val createdAtUtc =
            dsl.insertInto(ORGANIZATIONS)
                .set(ORGANIZATIONS.ID, id)
                .set(ORGANIZATIONS.NAME, organization.name)
                .set(ORGANIZATIONS.DESCRIPTION, organization.description)
                .set(ORGANIZATIONS.LOGO_ATTACHMENT_ID, organization.logoAttachmentId)
                .set(ORGANIZATIONS.IS_ACCEPTING_JOIN_REQUESTS, organization.isAcceptingJoinRequests)
                .set(ORGANIZATIONS.CREATED_AT_UTC, organization.createdAt.atOffset(ZoneOffset.UTC))
                .set(ORGANIZATIONS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .onConflict(ORGANIZATIONS.ID)
                .doUpdate()
                .set(ORGANIZATIONS.NAME, organization.name)
                .set(ORGANIZATIONS.DESCRIPTION, organization.description)
                .set(ORGANIZATIONS.LOGO_ATTACHMENT_ID, organization.logoAttachmentId)
                .set(ORGANIZATIONS.IS_ACCEPTING_JOIN_REQUESTS, organization.isAcceptingJoinRequests)
                .set(ORGANIZATIONS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .returning(ORGANIZATIONS.CREATED_AT_UTC)
                .fetchOne(ORGANIZATIONS.CREATED_AT_UTC)
        organization.createdAt = requireNotNull(createdAtUtc).toInstant()
        organization.updatedAt = now
        return organization
    }

    override fun findById(id: UUID): Optional<Organization> =
        Optional.ofNullable(dsl.selectFrom(ORGANIZATIONS).where(ORGANIZATIONS.ID.eq(id)).fetchOne()?.toOrganization())

    override fun findByIdForUpdate(id: UUID): Optional<Organization> =
        Optional.ofNullable(dsl.selectFrom(ORGANIZATIONS).where(ORGANIZATIONS.ID.eq(id)).forNoKeyUpdate().fetchOne()?.toOrganization())

    override fun findAllByIdIn(ids: Collection<UUID>): List<Organization> =
        dsl.selectFrom(ORGANIZATIONS).where(ORGANIZATIONS.ID.`in`(ids)).fetch().map { it.toOrganization() }

    override fun existsByNameIgnoreCase(
        name: String,
        excludeOrganizationId: UUID?,
    ): Boolean {
        val sameNameCondition = DSL.lower(ORGANIZATIONS.NAME).eq(DSL.lower(DSL.`val`(name)))
        val condition = excludeOrganizationId?.let { sameNameCondition.and(ORGANIZATIONS.ID.ne(it)) } ?: sameNameCondition
        return dsl.fetchExists(ORGANIZATIONS, condition)
    }

    private fun OrganizationsRecord.toOrganization(): Organization =
        Organization(
            name = requireNotNull(name),
            description = description,
            logoAttachmentId = logoAttachmentId,
            isAcceptingJoinRequests = requireNotNull(isAcceptingJoinRequests),
        ).apply {
            id = requireNotNull(this@toOrganization.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }
}
