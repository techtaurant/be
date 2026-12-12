package com.techtaurant.mainserver.organization.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.common.jooq.postgresEnumValue
import com.techtaurant.mainserver.jooq.tables.OrganizationInvites.Companion.ORGANIZATION_INVITES
import com.techtaurant.mainserver.jooq.tables.records.OrganizationInvitesRecord
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationInvite
import com.techtaurant.mainserver.organization.enums.OrganizationInviteStatus
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class OrganizationInviteJooqRepository(
    private val dsl: DSLContext,
) : OrganizationInviteRepository {
    // 초대가 만들어진 뒤에는 상태만 바뀌므로, 이미 저장된 초대를 다시 저장하면 상태와 수정 시각만 갱신한다.
    override fun save(invite: OrganizationInvite): OrganizationInvite {
        val id = invite.id ?: UuidCreator.getTimeOrderedEpoch().also { invite.id = it }
        val now = Instant.now()
        val createdAtUtc =
            dsl.insertInto(ORGANIZATION_INVITES)
                .set(ORGANIZATION_INVITES.ID, id)
                .set(ORGANIZATION_INVITES.ORGANIZATION_ID, requireNotNull(invite.organization.id))
                .set(ORGANIZATION_INVITES.INVITEE_USER_ID, requireNotNull(invite.invitee.id))
                .set(ORGANIZATION_INVITES.INVITER_USER_ID, requireNotNull(invite.inviter.id))
                .set(ORGANIZATION_INVITES.ROLE, postgresEnumValue("organization_role", invite.role))
                .set(ORGANIZATION_INVITES.STATUS, postgresEnumValue("organization_invite_status", invite.status))
                .set(ORGANIZATION_INVITES.EXPIRES_AT_UTC, invite.expiresAt.atOffset(ZoneOffset.UTC))
                .set(ORGANIZATION_INVITES.CREATED_AT_UTC, invite.createdAt.atOffset(ZoneOffset.UTC))
                .set(ORGANIZATION_INVITES.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .onConflict(ORGANIZATION_INVITES.ID)
                .doUpdate()
                .set(ORGANIZATION_INVITES.STATUS, postgresEnumValue("organization_invite_status", invite.status))
                .set(ORGANIZATION_INVITES.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .returning(ORGANIZATION_INVITES.CREATED_AT_UTC)
                .fetchOne(ORGANIZATION_INVITES.CREATED_AT_UTC)
        invite.createdAt = requireNotNull(createdAtUtc).toInstant()
        invite.updatedAt = now
        return invite
    }

    override fun findById(inviteId: UUID): OrganizationInvite? =
        dsl.selectFrom(ORGANIZATION_INVITES)
            .where(ORGANIZATION_INVITES.ID.eq(inviteId))
            .fetchOne()
            ?.toOrganizationInvite()

    override fun findAllByOrganizationIdAndStatus(
        organizationId: UUID,
        status: OrganizationInviteStatus,
    ): List<OrganizationInvite> =
        dsl.selectFrom(ORGANIZATION_INVITES)
            .where(
                ORGANIZATION_INVITES.ORGANIZATION_ID.eq(organizationId)
                    .and(ORGANIZATION_INVITES.STATUS.eq(postgresEnumValue("organization_invite_status", status))),
            )
            .orderBy(ORGANIZATION_INVITES.CREATED_AT_UTC.asc(), ORGANIZATION_INVITES.ID.asc())
            .fetch()
            .map { it.toOrganizationInvite() }

    override fun findAllByInviteeUserIdAndStatus(
        inviteeUserId: UUID,
        status: OrganizationInviteStatus,
    ): List<OrganizationInvite> =
        dsl.selectFrom(ORGANIZATION_INVITES)
            .where(
                ORGANIZATION_INVITES.INVITEE_USER_ID.eq(inviteeUserId)
                    .and(ORGANIZATION_INVITES.STATUS.eq(postgresEnumValue("organization_invite_status", status))),
            )
            .orderBy(ORGANIZATION_INVITES.CREATED_AT_UTC.asc(), ORGANIZATION_INVITES.ID.asc())
            .fetch()
            .map { it.toOrganizationInvite() }

    private fun OrganizationInvitesRecord.toOrganizationInvite(): OrganizationInvite =
        OrganizationInvite(
            organization = organizationReference(requireNotNull(organizationId)),
            invitee = userReference(requireNotNull(inviteeUserId)),
            inviter = userReference(requireNotNull(inviterUserId)),
            role = OrganizationRole.valueOf(requireNotNull(role)),
            expiresAt = requireNotNull(expiresAtUtc).toInstant(),
            status = OrganizationInviteStatus.valueOf(requireNotNull(status)),
        ).apply {
            id = requireNotNull(this@toOrganizationInvite.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private fun organizationReference(organizationId: UUID): Organization =
        Organization(name = "", description = null, logoAttachmentId = null).apply { id = organizationId }

    private fun userReference(userId: UUID): User = User("", "", OAuthProvider.GOOGLE, "", UserRole.USER, "").apply { id = userId }
}
