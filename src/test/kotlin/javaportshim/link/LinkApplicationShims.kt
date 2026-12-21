package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.link.dto.CreateLinkCrawlBatchRequest
import com.techtaurant.mainserver.link.dto.LinkCrawlBatchResponse
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlBatchRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlRunRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.post.application.TagWriteService
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.transaction.support.TransactionOperations
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.
// 생성자 shim에 타입 파라미터를 둔 것은 위치 인자 호출이 Java 생성자로 가게 하려는 것이다. 제네릭이 아닌 후보가 우선하므로 이름 붙인 인자 호출만 이 함수로 온다.

fun <T : LinkRepository> LinkCrawlLinkCollector(
    linkRepository: T,
    userLinkRepository: UserLinkRepository,
    tagWriteService: TagWriteService,
    linkCrawlFailedJobRepository: LinkCrawlFailedJobRepository,
): LinkCrawlLinkCollector = LinkCrawlLinkCollector(linkRepository, userLinkRepository, tagWriteService, linkCrawlFailedJobRepository)

fun <T : LinkCrawlRunRepository> LinkCrawlRunExecutor(
    linkCrawlRunRepository: T,
    linkCrawlFailedJobRepository: LinkCrawlFailedJobRepository,
    linkCrawlLinkCollector: LinkCrawlLinkCollector,
    linkDocumentFetcher: LinkDocumentFetcher,
    transactionOperations: TransactionOperations,
): LinkCrawlRunExecutor =
    LinkCrawlRunExecutor(
        linkCrawlRunRepository,
        linkCrawlFailedJobRepository,
        linkCrawlLinkCollector,
        linkDocumentFetcher,
        transactionOperations,
    )

fun <T : LinkCrawlRunRepository> LinkCrawlFailedJobRetryService(
    linkCrawlRunRepository: T,
    linkCrawlFailedJobRepository: LinkCrawlFailedJobRepository,
    linkCrawlLinkCollector: LinkCrawlLinkCollector,
    linkDocumentFetcher: LinkDocumentFetcher,
    transactionOperations: TransactionOperations,
): LinkCrawlFailedJobRetryService =
    LinkCrawlFailedJobRetryService(
        linkCrawlRunRepository,
        linkCrawlFailedJobRepository,
        linkCrawlLinkCollector,
        linkDocumentFetcher,
        transactionOperations,
    )

fun <T : LinkCrawlBatchRepository> LinkBatchRunService(
    linkCrawlBatchRepository: T,
    linkCrawlRunRepository: LinkCrawlRunRepository,
    linkCrawlFailedJobRepository: LinkCrawlFailedJobRepository,
    linkCrawlRunExecutor: LinkCrawlRunExecutor,
    linkCrawlFailedJobRetryService: LinkCrawlFailedJobRetryService,
    linkDocumentFetcher: LinkDocumentFetcher,
    transactionOperations: TransactionOperations,
): LinkBatchRunService =
    LinkBatchRunService(
        linkCrawlBatchRepository,
        linkCrawlRunRepository,
        linkCrawlFailedJobRepository,
        linkCrawlRunExecutor,
        linkCrawlFailedJobRetryService,
        linkDocumentFetcher,
        transactionOperations,
    )

fun <T : LinkCrawlBatchRepository> LinkCrawlBatchAdminService(
    linkCrawlBatchRepository: T,
    userRepository: UserRepository,
    linkBatchRunService: LinkBatchRunService,
): LinkCrawlBatchAdminService = LinkCrawlBatchAdminService(linkCrawlBatchRepository, userRepository, linkBatchRunService)

fun <T : LinkCrawlBatchRepository> LinkBatchScheduler(
    linkCrawlBatchRepository: T,
    linkBatchRunService: LinkBatchRunService,
): LinkBatchScheduler = LinkBatchScheduler(linkCrawlBatchRepository, linkBatchRunService)

fun LinkCrawlBatchAdminService.createBatch(
    companyUserId: UUID,
    request: CreateLinkCrawlBatchRequest,
): LinkCrawlBatchResponse = this.createBatch(companyUserId, request)

fun LinkViewLogService.recordView(
    linkId: UUID,
    userId: UUID?,
    ipAddress: String?,
    userAgent: String?,
) = this.recordView(linkId, userId, ipAddress, userAgent)
