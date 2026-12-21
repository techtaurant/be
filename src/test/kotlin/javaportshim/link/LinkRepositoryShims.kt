package com.techtaurant.mainserver.link.infrastructure.out

import com.techtaurant.mainserver.link.dto.LinkCursor
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob
import com.techtaurant.mainserver.link.enums.LinkPeriod
import com.techtaurant.mainserver.link.enums.LinkSortType
import org.springframework.data.domain.Pageable
import java.time.Instant
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun LinkRepositoryCustom.findPublicLinkIds(
    cursor: LinkCursor?,
    limit: Int,
    sortType: LinkSortType,
    period: LinkPeriod,
    sourceCompanyUserId: UUID?,
    tag: String?,
): List<RankedLinkId> = this.findPublicLinkIds(cursor, limit, sortType, period, sourceCompanyUserId, tag)

fun LinkCrawlFailedJobRepositoryCustom.findRetryableAutomaticJobs(
    maxFailureCount: Int,
    retryableBefore: Instant,
    pageable: Pageable,
): List<LinkCrawlFailedJob> = this.findRetryableAutomaticJobs(maxFailureCount, retryableBefore, pageable)

fun LinkCrawlFailedJobRepositoryCustom.findAllByBatchIdFilteredByResolution(
    batchId: UUID,
    resolved: Boolean?,
): List<LinkCrawlFailedJob> = this.findAllByBatchIdFilteredByResolution(batchId, resolved)

fun LinkCrawlFailedJobRepositoryCustom.recordFailure(
    batchId: UUID,
    articleUrl: String,
    lastRunId: UUID,
    errorStatusCode: Int,
    errorMessage: String,
    failedAt: Instant,
) = this.recordFailure(batchId, articleUrl, lastRunId, errorStatusCode, errorMessage, failedAt)
