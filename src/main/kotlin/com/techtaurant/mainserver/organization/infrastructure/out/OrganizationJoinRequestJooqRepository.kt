package com.techtaurant.mainserver.organization.infrastructure.out

import com.github.f4b6a3.uuid.UuidCreator
import com.techtaurant.mainserver.common.jooq.postgresEnumValue
import com.techtaurant.mainserver.jooq.tables.OrganizationJoinRequests.Companion.ORGANIZATION_JOIN_REQUESTS
import com.techtaurant.mainserver.jooq.tables.records.OrganizationJoinRequestsRecord
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationJoinRequest
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@Repository
class OrganizationJoinRequestJooqRepository(
    private val dsl: DSLContext,
) : OrganizationJoinRequestRepository {
    // 요청이 만들어진 뒤에는 처리 결과만 바뀌므로, 이미 저장된 요청을 다시 저장하면 상태·처리 정보와 수정 시각만 갱신한다.
    override fun save(joinRequest: OrganizationJoinRequest): OrganizationJoinRequest {
        val id = joinRequest.id ?: UuidCreator.getTimeOrderedEpoch().also { joinRequest.id = it }
        val now = Instant.now()
        val status = postgresEnumValue("organization_join_request_status", joinRequest.status)
        val resolverUserId = joinRequest.resolver?.id
        val resolvedAtUtc = joinRequest.resolvedAt?.atOffset(ZoneOffset.UTC)
        val createdAtUtc =
            dsl.insertInto(ORGANIZATION_JOIN_REQUESTS)
                .set(ORGANIZATION_JOIN_REQUESTS.ID, id)
                .set(ORGANIZATION_JOIN_REQUESTS.ORGANIZATION_ID, requireNotNull(joinRequest.organization.id))
                .set(ORGANIZATION_JOIN_REQUESTS.REQUESTER_USER_ID, requireNotNull(joinRequest.requester.id))
                .set(ORGANIZATION_JOIN_REQUESTS.RESOLVER_USER_ID, resolverUserId)
                .set(ORGANIZATION_JOIN_REQUESTS.MESSAGE, joinRequest.message)
                .set(ORGANIZATION_JOIN_REQUESTS.STATUS, status)
                .set(ORGANIZATION_JOIN_REQUESTS.RESOLVED_AT_UTC, resolvedAtUtc)
                .set(ORGANIZATION_JOIN_REQUESTS.CREATED_AT_UTC, joinRequest.createdAt.atOffset(ZoneOffset.UTC))
                .set(ORGANIZATION_JOIN_REQUESTS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .onConflict(ORGANIZATION_JOIN_REQUESTS.ID)
                .doUpdate()
                .set(ORGANIZATION_JOIN_REQUESTS.STATUS, status)
                .set(ORGANIZATION_JOIN_REQUESTS.RESOLVER_USER_ID, resolverUserId)
                .set(ORGANIZATION_JOIN_REQUESTS.RESOLVED_AT_UTC, resolvedAtUtc)
                .set(ORGANIZATION_JOIN_REQUESTS.UPDATED_AT_UTC, now.atOffset(ZoneOffset.UTC))
                .returning(ORGANIZATION_JOIN_REQUESTS.CREATED_AT_UTC)
                .fetchOne(ORGANIZATION_JOIN_REQUESTS.CREATED_AT_UTC)
        joinRequest.createdAt = requireNotNull(createdAtUtc).toInstant()
        joinRequest.updatedAt = now
        return joinRequest
    }

    override fun findById(joinRequestId: UUID): OrganizationJoinRequest? =
        dsl.selectFrom(ORGANIZATION_JOIN_REQUESTS)
            .where(ORGANIZATION_JOIN_REQUESTS.ID.eq(joinRequestId))
            .fetchOne()
            ?.toOrganizationJoinRequest()

    // 만료 배치가 없으므로 상태가 PENDING이어도 처리 기한이 지난 요청은 빼고, 최근 요청부터 돌려준다.
    override fun findAllPendingByOrganizationId(
        organizationId: UUID,
        now: Instant,
    ): List<OrganizationJoinRequest> {
        val pendingSince = now.minus(OrganizationJoinRequest.PENDING_VALID_DURATION).atOffset(ZoneOffset.UTC)
        return dsl.selectFrom(ORGANIZATION_JOIN_REQUESTS)
            .where(
                ORGANIZATION_JOIN_REQUESTS.ORGANIZATION_ID.eq(organizationId)
                    .and(
                        ORGANIZATION_JOIN_REQUESTS.STATUS.eq(
                            postgresEnumValue("organization_join_request_status", OrganizationJoinRequestStatus.PENDING),
                        ),
                    )
                    .and(ORGANIZATION_JOIN_REQUESTS.CREATED_AT_UTC.gt(pendingSince)),
            )
            .orderBy(ORGANIZATION_JOIN_REQUESTS.CREATED_AT_UTC.desc(), ORGANIZATION_JOIN_REQUESTS.ID.desc())
            .fetch()
            .map { it.toOrganizationJoinRequest() }
    }

    // 같은 조직·사용자의 PENDING 요청은 부분 유니크 인덱스로 하나뿐이다.
    // 처리 기한이 지난 요청도 돌려주므로, 대기 중인지는 호출하는 쪽이 isPendingAt으로 판정한다.
    override fun findPendingByOrganizationIdAndRequesterUserId(
        organizationId: UUID,
        requesterUserId: UUID,
    ): OrganizationJoinRequest? =
        dsl.selectFrom(ORGANIZATION_JOIN_REQUESTS)
            .where(
                ORGANIZATION_JOIN_REQUESTS.ORGANIZATION_ID.eq(organizationId)
                    .and(ORGANIZATION_JOIN_REQUESTS.REQUESTER_USER_ID.eq(requesterUserId))
                    .and(
                        ORGANIZATION_JOIN_REQUESTS.STATUS.eq(
                            postgresEnumValue("organization_join_request_status", OrganizationJoinRequestStatus.PENDING),
                        ),
                    ),
            )
            .fetchOne()
            ?.toOrganizationJoinRequest()

    private fun OrganizationJoinRequestsRecord.toOrganizationJoinRequest(): OrganizationJoinRequest =
        OrganizationJoinRequest(
            organization = organizationReference(requireNotNull(organizationId)),
            requester = userReference(requireNotNull(requesterUserId)),
            message = message,
            status = OrganizationJoinRequestStatus.valueOf(requireNotNull(status)),
            resolver = resolverUserId?.let { userReference(it) },
            resolvedAt = resolvedAtUtc?.toInstant(),
        ).apply {
            id = requireNotNull(this@toOrganizationJoinRequest.id)
            createdAt = requireNotNull(createdAtUtc).toInstant()
            updatedAt = requireNotNull(updatedAtUtc).toInstant()
        }

    private fun organizationReference(organizationId: UUID): Organization =
        Organization(name = "", description = null, logoAttachmentId = null).apply { id = organizationId }

    private fun userReference(userId: UUID): User = User("", "", OAuthProvider.GOOGLE, "", UserRole.USER, "").apply { id = userId }
}
