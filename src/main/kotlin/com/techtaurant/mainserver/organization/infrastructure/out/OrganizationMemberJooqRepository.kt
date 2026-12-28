package com.techtaurant.mainserver.organization.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.OrganizationMembers.Companion.ORGANIZATION_MEMBERS
import com.techtaurant.mainserver.jooq.tables.records.OrganizationMembersRecord
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class OrganizationMemberJooqRepository(
    private val dsl: DSLContext,
) : OrganizationMemberRepository {
    override fun save(member: OrganizationMember): OrganizationMember {
        val id = member.id ?: UuidCreator.getTimeOrderedEpoch().also { member.id = it }
        val now = Instant.now()
        val createdAtUtc =
            dsl.insertInto(ORGANIZATION_MEMBERS)
                .set(ORGANIZATION_MEMBERS.ID, id)
                .set(ORGANIZATION_MEMBERS.ORGANIZATION_ID, requireNotNull(member.organization.id))
                .set(ORGANIZATION_MEMBERS.USER_ID, requireNotNull(member.user.id))
                .set(ORGANIZATION_MEMBERS.ROLE, member.role)
                .set(ORGANIZATION_MEMBERS.CREATED_AT_UTC, member.createdAt.atOffset(ZoneOffset.UTC))
                .set(ORGANIZATION_MEMBERS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .onConflict(ORGANIZATION_MEMBERS.ID)
                .doUpdate()
                .set(ORGANIZATION_MEMBERS.ROLE, member.role)
                .set(ORGANIZATION_MEMBERS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .returning(ORGANIZATION_MEMBERS.CREATED_AT_UTC)
                .fetchOne(ORGANIZATION_MEMBERS.CREATED_AT_UTC)
        member.createdAt = requireNotNull(createdAtUtc).toInstant()
        member.updatedAt = now
        return member
    }

    override fun findByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    ): OrganizationMember? =
        dsl.selectFrom(ORGANIZATION_MEMBERS)
            .where(ORGANIZATION_MEMBERS.ORGANIZATION_ID.eq(organizationId).and(ORGANIZATION_MEMBERS.USER_ID.eq(userId)))
            .fetchOne()
            ?.toOrganizationMember()

    override fun findAllByOrganizationId(organizationId: UUID): List<OrganizationMember> =
        dsl.selectFrom(ORGANIZATION_MEMBERS)
            .where(ORGANIZATION_MEMBERS.ORGANIZATION_ID.eq(organizationId))
            .orderBy(ORGANIZATION_MEMBERS.CREATED_AT_UTC.asc(), ORGANIZATION_MEMBERS.ID.asc())
            .fetch()
            .map { it.toOrganizationMember() }

    override fun findAllByUserId(userId: UUID): List<OrganizationMember> =
        dsl.selectFrom(ORGANIZATION_MEMBERS)
            .where(ORGANIZATION_MEMBERS.USER_ID.eq(userId))
            .orderBy(ORGANIZATION_MEMBERS.CREATED_AT_UTC.asc(), ORGANIZATION_MEMBERS.ID.asc())
            .fetch()
            .map { it.toOrganizationMember() }

    override fun findAllByUserIdAndOrganizationIdIn(
        userId: UUID,
        organizationIds: Collection<UUID>,
    ): List<OrganizationMember> =
        dsl.selectFrom(ORGANIZATION_MEMBERS)
            .where(ORGANIZATION_MEMBERS.USER_ID.eq(userId).and(ORGANIZATION_MEMBERS.ORGANIZATION_ID.`in`(organizationIds)))
            .fetch()
            .map { it.toOrganizationMember() }

    override fun deleteByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    ) {
        dsl.deleteFrom(ORGANIZATION_MEMBERS)
            .where(ORGANIZATION_MEMBERS.ORGANIZATION_ID.eq(organizationId).and(ORGANIZATION_MEMBERS.USER_ID.eq(userId)))
            .execute()
    }

    override fun countByOrganizationId(organizationId: UUID): Long =
        dsl.fetchCount(ORGANIZATION_MEMBERS, ORGANIZATION_MEMBERS.ORGANIZATION_ID.eq(organizationId)).toLong()

    override fun countByOrganizationIds(organizationIds: Collection<UUID>): Map<UUID, Long> {
        if (organizationIds.isEmpty()) {
            return emptyMap()
        }
        return dsl.select(ORGANIZATION_MEMBERS.ORGANIZATION_ID, DSL.count())
            .from(ORGANIZATION_MEMBERS)
            .where(ORGANIZATION_MEMBERS.ORGANIZATION_ID.`in`(organizationIds))
            .groupBy(ORGANIZATION_MEMBERS.ORGANIZATION_ID)
            .fetch()
            .associate { it.value1()!! to it.value2().toLong() }
    }

    override fun countByOrganizationIdAndRole(
        organizationId: UUID,
        role: OrganizationRole,
    ): Long =
        dsl.fetchCount(
            ORGANIZATION_MEMBERS,
            ORGANIZATION_MEMBERS.ORGANIZATION_ID.eq(organizationId)
                .and(ORGANIZATION_MEMBERS.ROLE.eq(role)),
        ).toLong()

    private fun OrganizationMembersRecord.toOrganizationMember(): OrganizationMember =
        OrganizationMember(
            organization = organizationReference(requireNotNull(organizationId)),
            user = userReference(requireNotNull(userId)),
            role = requireNotNull(role),
        ).apply {
            id = requireNotNull(this@toOrganizationMember.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private fun organizationReference(organizationId: UUID): Organization =
        Organization(name = "", description = null, logoAttachmentId = null).apply { id = organizationId }

    private fun userReference(userId: UUID): User =
        User(
            name = "",
            email = "",
            provider = OAuthProvider.GOOGLE,
            identifier = "",
            role = UserRole.USER,
            profileImageUrl = "",
        ).apply { id = userId }
}
