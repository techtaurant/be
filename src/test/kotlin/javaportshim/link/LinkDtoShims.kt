package com.techtaurant.mainserver.link.dto

import com.techtaurant.mainserver.link.enums.LinkSortType
import java.time.Instant
import java.util.UUID

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun LinkCursor(
    sortType: LinkSortType,
    sortValue: Long,
    sortInstant: Instant,
    id: UUID,
): LinkCursor = LinkCursor.builder().sortType(sortType).sortValue(sortValue).sortInstant(sortInstant).id(id).build()

fun CreateLinkCrawlBatchRequest(
    name: String,
    baseUrl: String,
    pageUriTemplate: String,
    itemSelector: String,
    articleLinkSelector: String,
    titleSelector: String,
    summarySelector: String? = null,
    createdAtSelectors: List<String>? = null,
    tagNames: List<String>? = null,
    cronExpression: String,
    startPage: Int? = null,
    endPage: Int? = null,
    active: Boolean? = null,
): CreateLinkCrawlBatchRequest {
    val builder =
        CreateLinkCrawlBatchRequest.builder()
            .name(name)
            .baseUrl(baseUrl)
            .pageUriTemplate(pageUriTemplate)
            .itemSelector(itemSelector)
            .articleLinkSelector(articleLinkSelector)
            .titleSelector(titleSelector)
            .summarySelector(summarySelector)
            .cronExpression(cronExpression)
    createdAtSelectors?.let(builder::createdAtSelectors)
    tagNames?.let(builder::tagNames)
    startPage?.let(builder::startPage)
    endPage?.let(builder::endPage)
    active?.let(builder::active)
    return builder.build()
}

fun LinkBatchRunResponse(
    collectedCount: Int,
    newLinkCount: Int,
    existingLinkCount: Int,
    skippedCount: Int,
    failedJobCount: Int? = null,
): LinkBatchRunResponse {
    val builder =
        LinkBatchRunResponse.builder()
            .collectedCount(collectedCount)
            .newLinkCount(newLinkCount)
            .existingLinkCount(existingLinkCount)
            .skippedCount(skippedCount)
    failedJobCount?.let(builder::failedJobCount)
    return builder.build()
}
