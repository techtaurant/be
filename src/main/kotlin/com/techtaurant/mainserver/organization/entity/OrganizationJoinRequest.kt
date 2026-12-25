package com.techtaurant.mainserver.organization.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.organization.enums.OrganizationJoinRequestStatus
import com.techtaurant.mainserver.user.entity.User
import java.time.Duration
import java.time.Instant

/**
 * 조직 가입 요청 엔티티
 * 비멤버가 보낸 요청을 관리자가 승인하면 멤버가 된다. 처리된 요청은 상태와 처리 정보만 바뀐 채 이력으로 남는다.
 *
 * @property resolver 요청을 승인하거나 거절한 관리자 (처리 전이면 null)
 * @property resolvedAt 요청이 승인·거절된 시각 (처리 전이면 null)
 */
class OrganizationJoinRequest(
    val organization: Organization,
    val requester: User,
    val message: String?,
    var status: OrganizationJoinRequestStatus = OrganizationJoinRequestStatus.PENDING,
    var resolver: User? = null,
    var resolvedAt: Instant? = null,
) : EntityBase() {
    // 만료는 배치 없이 읽는 시점에 판정하므로, 상태가 PENDING이어도 처리 기한이 지났으면 대기 중이 아니다.
    fun isPendingAt(now: Instant): Boolean =
        status == OrganizationJoinRequestStatus.PENDING && createdAt.plus(PENDING_VALID_DURATION).isAfter(now)

    companion object {
        // 만료는 배치 없이 읽는 시점에 판정하므로, 이 기간이 지난 PENDING 요청은 조회에서 대기 요청으로 보지 않는다.
        val PENDING_VALID_DURATION: Duration = Duration.ofDays(30)
    }
}
