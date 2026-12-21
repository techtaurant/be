package com.techtaurant.mainserver.link.entity

import com.techtaurant.mainserver.link.enums.LinkCrawlRunStatus
import com.techtaurant.mainserver.link.enums.LinkCrawlRunTriggerType
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.user.entity.User
import java.time.Instant
import java.time.LocalDate

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.

fun Link(
    title: String,
    url: String,
    summary: String,
    tags: MutableSet<Tag>? = null,
    viewCount: Long? = null,
    likeCount: Long? = null,
    createdAt: Instant? = null,
): Link {
    val builder = Link.builder().title(title).url(url).summary(summary)
    tags?.let(builder::tags)
    viewCount?.let(builder::viewCount)
    likeCount?.let(builder::likeCount)
    createdAt?.let(builder::createdAt)
    return builder.build()
}

fun UserLink(
    user: User,
    link: Link,
): UserLink = UserLink.builder().user(user).link(link).build()

fun LinkCrawlBatch(
    companyUser: User,
    name: String,
    baseUrl: String,
    pageUriTemplate: String,
    itemSelector: String,
    articleLinkSelector: String,
    titleSelector: String,
    summarySelector: String? = null,
    createdAtSelectors: String? = null,
    tagNames: String? = null,
    cronExpression: String,
    startPage: Int? = null,
    endPage: Int? = null,
    active: Boolean? = null,
    lastTriggeredAt: Instant? = null,
): LinkCrawlBatch {
    val builder =
        LinkCrawlBatch.builder()
            .companyUser(companyUser)
            .name(name)
            .baseUrl(baseUrl)
            .pageUriTemplate(pageUriTemplate)
            .itemSelector(itemSelector)
            .articleLinkSelector(articleLinkSelector)
            .titleSelector(titleSelector)
            .summarySelector(summarySelector)
            .createdAtSelectors(createdAtSelectors)
            .tagNames(tagNames)
            .cronExpression(cronExpression)
            .lastTriggeredAt(lastTriggeredAt)
    startPage?.let(builder::startPage)
    endPage?.let(builder::endPage)
    active?.let(builder::active)
    return builder.build()
}

fun LinkCrawlRun(
    batch: LinkCrawlBatch,
    triggerType: LinkCrawlRunTriggerType,
    status: LinkCrawlRunStatus,
    collectedCount: Int? = null,
    newLinkCount: Int? = null,
    existingLinkCount: Int? = null,
    skippedCount: Int? = null,
    failedJobCount: Int? = null,
    errorStatusCode: Int? = null,
    errorMessage: String? = null,
    startedAt: Instant,
    finishedAt: Instant,
): LinkCrawlRun {
    val builder =
        LinkCrawlRun.builder()
            .batch(batch)
            .triggerType(triggerType)
            .status(status)
            .errorStatusCode(errorStatusCode)
            .errorMessage(errorMessage)
            .startedAt(startedAt)
            .finishedAt(finishedAt)
    collectedCount?.let(builder::collectedCount)
    newLinkCount?.let(builder::newLinkCount)
    existingLinkCount?.let(builder::existingLinkCount)
    skippedCount?.let(builder::skippedCount)
    failedJobCount?.let(builder::failedJobCount)
    return builder.build()
}

fun LinkCrawlFailedJob(
    batch: LinkCrawlBatch,
    articleUrl: String,
    errorStatusCode: Int,
    errorMessage: String,
    failureCount: Int? = null,
    resolvedAt: Instant? = null,
    lastFailedAt: Instant? = null,
    lastRun: LinkCrawlRun? = null,
): LinkCrawlFailedJob {
    val builder =
        LinkCrawlFailedJob.builder()
            .batch(batch)
            .articleUrl(articleUrl)
            .errorStatusCode(errorStatusCode)
            .errorMessage(errorMessage)
            .resolvedAt(resolvedAt)
            .lastRun(lastRun)
    failureCount?.let(builder::failureCount)
    lastFailedAt?.let(builder::lastFailedAt)
    return builder.build()
}

fun LinkDailyStats(
    link: Link,
    statDate: LocalDate,
    viewCount: Long? = null,
    likeCount: Long? = null,
    saveCount: Long? = null,
): LinkDailyStats {
    val builder = LinkDailyStats.builder().link(link).statDate(statDate)
    viewCount?.let(builder::viewCount)
    likeCount?.let(builder::likeCount)
    saveCount?.let(builder::saveCount)
    return builder.build()
}
