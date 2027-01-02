package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch
import com.techtaurant.mainserver.link.entity.LinkCrawlFailedJob
import com.techtaurant.mainserver.link.entity.UserLink
import com.techtaurant.mainserver.link.infrastructure.out.LinkCrawlFailedJobRepository
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.post.application.TagWriteService
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.user.entity.User
import org.springframework.stereotype.Service
import java.time.Instant

@Service
class LinkCrawlLinkCollector(
    private val linkRepository: LinkRepository,
    private val userLinkRepository: UserLinkRepository,
    private val tagWriteService: TagWriteService,
    private val linkCrawlFailedJobRepository: LinkCrawlFailedJobRepository,
) {
    internal fun tagResolverFor(batch: LinkCrawlBatch): LinkTagResolver {
        return LinkTagResolver(
            resolveLinkTagNames(batch.tagNames),
        ) { tagNames -> tagWriteService.resolveTags(tagNames, publisherId = null) }
    }

    internal fun saveLinkAndResolveFailedJob(
        snapshot: LinkSnapshot,
        batch: LinkCrawlBatch,
        tagResolver: LinkTagResolver,
    ): LinkCrawlLinkCollectResult {
        val collectResult = saveOrRefreshLink(snapshot, batch, tagResolver)
        markFailedJobResolvedByArticleUrl(batch, snapshot.url)
        return collectResult
    }

    private fun saveOrRefreshLink(
        snapshot: LinkSnapshot,
        batch: LinkCrawlBatch,
        tagResolver: LinkTagResolver,
    ): LinkCrawlLinkCollectResult {
        val canonicalUrl = LinkUrlNormalizer.toCanonicalUrl(snapshot.url)
        repeat(MAX_LINK_SAVE_ATTEMPTS) {
            val existingLink = linkRepository.findByCanonicalUrl(canonicalUrl) ?: linkRepository.findByUrl(snapshot.url)
            if (existingLink == null) {
                val newLink = createLink(snapshot, canonicalUrl, tagResolver.resolve())
                if (linkRepository.insertIfAbsent(newLink)) {
                    connectUserToLink(batch.companyUser, newLink)
                    return LinkCrawlLinkCollectResult.CREATED_NEW_LINK
                }
            } else if (fillCanonicalUrl(existingLink, canonicalUrl)) {
                return refreshAndConnectLink(existingLink, snapshot, batch)
            }
        }
        throw ApiException(DefaultStatus.SERVER_ERROR, "같은 주소의 링크가 동시에 바뀌어 저장하지 못했습니다")
    }

    private fun fillCanonicalUrl(
        existingLink: Link,
        canonicalUrl: String,
    ): Boolean {
        if (existingLink.canonicalUrl != null) {
            return true
        }
        existingLink.canonicalUrl = canonicalUrl
        return linkRepository.fillCanonicalUrlIfAbsent(requireNotNull(existingLink.id), canonicalUrl)
    }

    private fun refreshAndConnectLink(
        existingLink: Link,
        snapshot: LinkSnapshot,
        batch: LinkCrawlBatch,
    ): LinkCrawlLinkCollectResult {
        refreshExistingLink(existingLink, snapshot)
        val isConnected = connectUserToLink(batch.companyUser, existingLink)
        return if (isConnected) {
            LinkCrawlLinkCollectResult.CONNECTED_EXISTING_LINK
        } else {
            LinkCrawlLinkCollectResult.UPDATED_EXISTING_LINK
        }
    }

    /**
     * 수집에 성공했다는 것은 그 URL이 더 이상 실패 상태가 아니라는 뜻이므로 남아 있던 실패 기록을 닫는다.
     * 정기 실행, 재시도, 관리자 직접 등록이 모두 이 경로를 지나므로 해소 규칙이 경로별로 갈라지지 않는다.
     */
    private fun markFailedJobResolvedByArticleUrl(
        batch: LinkCrawlBatch,
        articleUrl: String,
    ) {
        val batchId = batch.id ?: return
        linkCrawlFailedJobRepository.markResolvedIfUnresolved(batchId, LinkCrawlFailedJob.truncateUrl(articleUrl), Instant.now())
    }

    private fun createLink(
        snapshot: LinkSnapshot,
        canonicalUrl: String,
        tags: Set<Tag>,
    ): Link =
        Link(
            title = snapshot.title,
            url = snapshot.url,
            summary = snapshot.summary,
            createdAt = snapshot.createdAt,
            canonicalUrl = canonicalUrl,
        ).apply {
            replaceTags(tags)
        }

    private fun refreshExistingLink(
        existingLink: Link,
        snapshot: LinkSnapshot,
    ) {
        if (existingLink.registrantUserId != null) {
            return
        }
        existingLink.title = snapshot.title
        if (snapshot.summary.isNotBlank()) {
            existingLink.summary = snapshot.summary
        }
        existingLink.createdAt = snapshot.createdAt
        linkRepository.save(existingLink)
    }

    private fun connectUserToLink(
        user: User,
        link: Link,
    ): Boolean {
        val userId = user.id ?: throw ApiException(DefaultStatus.SERVER_ERROR, "회사 사용자 ID가 없습니다")
        val linkId = link.id ?: throw ApiException(DefaultStatus.SERVER_ERROR, "링크 ID가 없습니다")

        if (userLinkRepository.findByUserIdAndLinkId(userId, linkId) == null) {
            userLinkRepository.save(UserLink(user = user, link = link))
            return true
        }

        return false
    }

    private fun resolveLinkTagNames(rawTagNames: String?): List<String> =
        rawTagNames.toLineList()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()

    private fun String?.toLineList(): List<String> {
        return this?.lineSequence()
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.toList()
            ?: emptyList()
    }

    private companion object {
        private const val MAX_LINK_SAVE_ATTEMPTS = 3
    }
}

internal enum class LinkCrawlLinkCollectResult {
    CREATED_NEW_LINK,
    CONNECTED_EXISTING_LINK,
    UPDATED_EXISTING_LINK,
}

internal class LinkTagResolver(
    private val tagNames: List<String>,
    private val resolveTags: (Collection<String>) -> Set<Tag>,
) {
    private var resolvedTags: Set<Tag>? = null

    fun resolve(): Set<Tag> {
        if (tagNames.isEmpty()) {
            return emptySet()
        }
        resolvedTags?.let { return it }
        return resolveTags(tagNames).also { resolvedTags = it }
    }
}
