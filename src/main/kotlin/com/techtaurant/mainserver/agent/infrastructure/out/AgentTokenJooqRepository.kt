package com.techtaurant.mainserver.agent.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.agent.dto.AgentTokenRoomResponse
import com.techtaurant.mainserver.agent.entity.AgentToken
import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.jooq.tables.AgentTokenRooms.Companion.AGENT_TOKEN_ROOMS
import com.techtaurant.mainserver.jooq.tables.AgentTokens.Companion.AGENT_TOKENS
import com.techtaurant.mainserver.jooq.tables.Tags.Companion.TAGS
import com.techtaurant.mainserver.jooq.tables.Users.Companion.USERS
import com.techtaurant.mainserver.jooq.tables.records.AgentTokensRecord
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class AgentTokenJooqRepository(
    private val dsl: DSLContext,
) : AgentTokenRepository {
    override fun findUnrevokedByHash(tokenHash: String): AgentToken? =
        dsl.selectFrom(AGENT_TOKENS)
            .where(AGENT_TOKENS.TOKEN_HASH.eq(tokenHash))
            .and(AGENT_TOKENS.REVOKED_AT_UTC.isNull)
            .fetchOne { it.toAgentToken() }

    override fun updateLastUsedAtIfOlder(
        tokenId: UUID,
        now: Instant,
        cutoff: Instant,
    ) {
        val lastUsed = AGENT_TOKENS.LAST_USED_AT_UTC
        dsl.update(AGENT_TOKENS)
            .set(lastUsed, now.atOffset(ZoneOffset.UTC))
            .where(AGENT_TOKENS.ID.eq(tokenId))
            .and(lastUsed.isNull.or(lastUsed.lt(cutoff.atOffset(ZoneOffset.UTC))))
            .execute()
    }

    override fun countActiveByOperatorUserId(
        operatorUserId: UUID,
        now: Instant,
    ): Int =
        dsl.fetchCount(
            AGENT_TOKENS,
            unrevokedByOperatorCondition(operatorUserId).and(AGENT_TOKENS.EXPIRES_AT_UTC.gt(now.atOffset(ZoneOffset.UTC))),
        )

    override fun findAllUnrevokedByOperatorUserId(operatorUserId: UUID): List<AgentToken> =
        dsl.selectFrom(AGENT_TOKENS)
            .where(unrevokedByOperatorCondition(operatorUserId))
            .orderBy(AGENT_TOKENS.CREATED_AT_UTC.desc(), AGENT_TOKENS.ID.desc())
            .fetch { it.toAgentToken() }

    override fun findRoomsByTokenIds(tokenIds: Collection<UUID>): Map<UUID, List<AgentTokenRoomResponse>> {
        if (tokenIds.isEmpty()) return emptyMap()
        return dsl.select(AGENT_TOKEN_ROOMS.AGENT_TOKEN_ID, TAGS.ID, TAGS.NAME)
            .from(AGENT_TOKEN_ROOMS)
            .join(TAGS).on(TAGS.ID.eq(AGENT_TOKEN_ROOMS.TAG_ID))
            .where(AGENT_TOKEN_ROOMS.AGENT_TOKEN_ID.`in`(tokenIds))
            .fetch()
            .groupBy({ it.value1()!! }, { AgentTokenRoomResponse(id = it.value2()!!, name = it.value3()!!) })
    }

    override fun revokeByIdAndOperatorUserId(
        tokenId: UUID,
        operatorUserId: UUID,
        revokedAt: Instant,
    ): Boolean {
        val now = revokedAt.atOffset(ZoneOffset.UTC)
        return dsl.update(AGENT_TOKENS)
            .set(AGENT_TOKENS.REVOKED_AT_UTC, now)
            .set(AGENT_TOKENS.UPDATED_AT_UTC, now)
            .where(AGENT_TOKENS.ID.eq(tokenId))
            .and(unrevokedByOperatorCondition(operatorUserId))
            .execute() == 1
    }

    private fun unrevokedByOperatorCondition(operatorUserId: UUID): Condition {
        val accountIds =
            dsl.select(USERS.ID)
                .from(USERS)
                .where(USERS.ID.eq(operatorUserId).or(USERS.OPERATOR_USER_ID.eq(operatorUserId)))
        return AGENT_TOKENS.ACCOUNT_USER_ID.`in`(accountIds).and(AGENT_TOKENS.REVOKED_AT_UTC.isNull)
    }

    override fun save(token: AgentToken): AgentToken =
        dsl.insertInto(AGENT_TOKENS)
            .set(AGENT_TOKENS.ID, token.id ?: UuidCreator.getTimeOrderedEpoch())
            .set(AGENT_TOKENS.ACCOUNT_USER_ID, token.accountUserId)
            .set(AGENT_TOKENS.NAME, token.name)
            .set(AGENT_TOKENS.TOKEN_PREFIX, token.tokenPrefix)
            .set(AGENT_TOKENS.TOKEN_HASH, token.tokenHash)
            .set(AGENT_TOKENS.CAN_READ, AgentTokenScope.READ in token.scopes)
            .set(AGENT_TOKENS.CAN_DRAFT, AgentTokenScope.DRAFT in token.scopes)
            .set(AGENT_TOKENS.CAN_REPLY, AgentTokenScope.REPLY in token.scopes)
            .set(AGENT_TOKENS.CAN_PUBLISH, AgentTokenScope.PUBLISH in token.scopes)
            .set(AGENT_TOKENS.IS_ROOM_RESTRICTED, token.isRoomRestricted)
            .set(AGENT_TOKENS.EXPIRES_AT_UTC, token.expiresAt.atOffset(ZoneOffset.UTC))
            .set(AGENT_TOKENS.CREATED_AT_UTC, token.createdAt.atOffset(ZoneOffset.UTC))
            .set(AGENT_TOKENS.UPDATED_AT_UTC, token.updatedAt.atOffset(ZoneOffset.UTC))
            .returning()
            .fetchSingle()
            .toAgentToken()

    override fun saveRooms(
        tokenId: UUID,
        roomIds: Collection<UUID>,
    ) {
        if (roomIds.isEmpty()) return
        dsl.insertInto(AGENT_TOKEN_ROOMS, AGENT_TOKEN_ROOMS.AGENT_TOKEN_ID, AGENT_TOKEN_ROOMS.TAG_ID)
            .valuesOfRows(roomIds.map { DSL.row(tokenId, it) })
            .execute()
    }

    private fun AgentTokensRecord.toAgentToken(): AgentToken =
        AgentToken(
            accountUserId = requireNotNull(accountUserId),
            name = requireNotNull(name),
            tokenPrefix = requireNotNull(tokenPrefix),
            tokenHash = requireNotNull(tokenHash),
            scopes =
                buildSet {
                    if (canRead == true) add(AgentTokenScope.READ)
                    if (canDraft == true) add(AgentTokenScope.DRAFT)
                    if (canReply == true) add(AgentTokenScope.REPLY)
                    if (canPublish == true) add(AgentTokenScope.PUBLISH)
                },
            expiresAt = requireNotNull(expiresAtUtc).toInstant(),
            isRoomRestricted = requireNotNull(isRoomRestricted),
            lastUsedAt = lastUsedAtUtc?.toInstant(),
        ).apply {
            id = requireNotNull(this@toAgentToken.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }
}
