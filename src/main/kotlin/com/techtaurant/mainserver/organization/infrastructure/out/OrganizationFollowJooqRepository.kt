package com.techtaurant.mainserver.organization.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.jooq.tables.OrganizationFollows.Companion.ORGANIZATION_FOLLOWS
import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.ZoneOffset
import java.util.UUID

@Repository
class OrganizationFollowJooqRepository(
    private val dsl: DSLContext,
) : OrganizationFollowRepository {
    override fun saveIfAbsent(follow: OrganizationFollow) {
        val id = follow.id ?: UuidCreator.getTimeOrderedEpoch()
        val followedAt = follow.createdAt.atOffset(ZoneOffset.UTC)
        dsl.insertInto(ORGANIZATION_FOLLOWS)
            .set(ORGANIZATION_FOLLOWS.ID, id)
            .set(ORGANIZATION_FOLLOWS.ORGANIZATION_ID, requireNotNull(follow.organization.id))
            .set(ORGANIZATION_FOLLOWS.USER_ID, requireNotNull(follow.user.id))
            .set(ORGANIZATION_FOLLOWS.CREATED_AT_UTC, followedAt)
            .set(ORGANIZATION_FOLLOWS.UPDATED_AT_UTC, followedAt)
            .onConflict(ORGANIZATION_FOLLOWS.ORGANIZATION_ID, ORGANIZATION_FOLLOWS.USER_ID)
            .doNothing()
            .execute()
    }

    override fun deleteByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    ) {
        dsl.deleteFrom(ORGANIZATION_FOLLOWS)
            .where(ORGANIZATION_FOLLOWS.ORGANIZATION_ID.eq(organizationId).and(ORGANIZATION_FOLLOWS.USER_ID.eq(userId)))
            .execute()
    }

    override fun countByOrganizationId(organizationId: UUID): Long =
        dsl.fetchCount(ORGANIZATION_FOLLOWS, ORGANIZATION_FOLLOWS.ORGANIZATION_ID.eq(organizationId)).toLong()

    override fun countByOrganizationIds(organizationIds: Collection<UUID>): Map<UUID, Long> {
        if (organizationIds.isEmpty()) {
            return emptyMap()
        }
        return dsl.select(ORGANIZATION_FOLLOWS.ORGANIZATION_ID, DSL.count())
            .from(ORGANIZATION_FOLLOWS)
            .where(ORGANIZATION_FOLLOWS.ORGANIZATION_ID.`in`(organizationIds))
            .groupBy(ORGANIZATION_FOLLOWS.ORGANIZATION_ID)
            .fetch()
            .associate { it.value1()!! to it.value2().toLong() }
    }

    override fun findFollowerIdsByOrganizationId(organizationId: UUID): List<UUID> =
        dsl.select(ORGANIZATION_FOLLOWS.USER_ID)
            .from(ORGANIZATION_FOLLOWS)
            .where(ORGANIZATION_FOLLOWS.ORGANIZATION_ID.eq(organizationId))
            .orderBy(ORGANIZATION_FOLLOWS.CREATED_AT_UTC.desc())
            .fetch(ORGANIZATION_FOLLOWS.USER_ID)
            .filterNotNull()

    override fun findOrganizationIdsByUserId(userId: UUID): List<UUID> =
        dsl.select(ORGANIZATION_FOLLOWS.ORGANIZATION_ID)
            .from(ORGANIZATION_FOLLOWS)
            .where(ORGANIZATION_FOLLOWS.USER_ID.eq(userId))
            .orderBy(ORGANIZATION_FOLLOWS.CREATED_AT_UTC.desc(), ORGANIZATION_FOLLOWS.ID.desc())
            .fetch(ORGANIZATION_FOLLOWS.ORGANIZATION_ID)
            .filterNotNull()

    override fun existsByOrganizationIdAndUserId(
        organizationId: UUID,
        userId: UUID,
    ): Boolean =
        dsl.fetchExists(
            ORGANIZATION_FOLLOWS,
            ORGANIZATION_FOLLOWS.ORGANIZATION_ID.eq(organizationId).and(ORGANIZATION_FOLLOWS.USER_ID.eq(userId)),
        )
}
