package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.common.lock.LockStatus
import com.techtaurant.mainserver.link.dto.CreateLinkRequest
import com.techtaurant.mainserver.link.dto.CreateLinkResponse
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.enums.LinkPreviewStatus
import com.techtaurant.mainserver.link.enums.LinkStatus
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.application.MessageWriteService
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.jooq.DSLContext
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.util.UriUtils
import java.sql.SQLException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
class LinkWriteService(
    private val linkRepository: LinkRepository,
    private val userRepository: UserRepository,
    private val linkPreviewService: LinkPreviewService,
    private val messageWriteService: MessageWriteService,
    private val linkSummaryReadService: LinkSummaryReadService,
    private val dsl: DSLContext,
) {
    @Transactional
    fun createLink(
        userId: UUID,
        request: CreateLinkRequest,
    ): CreateLinkResponse {
        val (linkId, created) = register(request.url, userId)
        val messageId =
            if (created) {
                val id = messageWriteService.createLinkMessage(userId, linkId, request.roomIds, request.content)
                connectRoomsAndRequestPreview(linkId, request.roomIds)
                id
            } else {
                null
            }
        val link = linkSummaryReadService.getLinkSummaries(listOf(linkId))[linkId] ?: throw ApiException(LinkStatus.LINK_NOT_FOUND)
        return CreateLinkResponse(link, messageId, isAlreadyRegistered = !created)
    }

    @Transactional
    fun findOrCreateLink(
        url: String,
        registrantUserId: UUID,
        roomIds: List<UUID>,
    ): UUID {
        val registration = register(url, registrantUserId)
        if (registration.created) connectRoomsAndRequestPreview(registration.id, roomIds)
        return registration.id
    }

    private fun connectRoomsAndRequestPreview(
        linkId: UUID,
        roomIds: List<UUID>,
    ) {
        linkRepository.insertLinkTags(linkId, roomIds.distinct())
        linkPreviewService.requestPreviewAfterCommit(linkId)
    }

    private fun register(
        url: String,
        registrantUserId: UUID,
    ): Registration {
        val address = RegistrableLinkUrlValidator.validate(url)
        if (address.url.length > Link.URL_MAX_LENGTH) throw ApiException(LinkStatus.INVALID_LINK_URL)
        if (!userRepository.existsByIdForKeyShare(registrantUserId)) throw ApiException(UserStatus.USER_NOT_FOUND)
        linkRepository.findByCanonicalUrl(address.canonicalUrl)?.id?.let { return Registration(it, created = false) }

        val since = Instant.now().minus(24, ChronoUnit.HOURS)
        if (linkRepository.countRegistrationsSince(registrantUserId, since) >= DAILY_REGISTRATION_LIMIT) {
            throw ApiException(LinkStatus.LINK_REGISTRATION_LIMIT_EXCEEDED)
        }
        val link =
            Link(
                title = initialTitle(address),
                url = address.url,
                summary = "",
                canonicalUrl = address.canonicalUrl,
                registrantUserId = registrantUserId,
                previewStatus = LinkPreviewStatus.PENDING,
            )
        return insertOrFind(link, address)
    }

    private fun insertOrFind(
        link: Link,
        address: NormalizedLinkUrl,
    ): Registration {
        dsl.execute("SET LOCAL lock_timeout = '3s'")
        val result =
            try {
                if (linkRepository.insertIfAbsent(link)) {
                    Registration(checkNotNull(link.id), created = true)
                } else {
                    Registration(findConflictingLinkId(address), created = false)
                }
            } catch (exception: RuntimeException) {
                if (generateSequence<Throwable>(exception) { it.cause }.any { it is SQLException && it.sqlState == "55P03" }) {
                    throw ApiException(LockStatus.LOCK_ACQUISITION_FAILED)
                }
                throw exception
            }
        // 잠금 대기 초과로 중단된 트랜잭션에서는 SET도 실패하므로 정상 경로에서만 복원한다.
        dsl.execute("SET LOCAL lock_timeout TO DEFAULT")
        return result
    }

    private fun findConflictingLinkId(address: NormalizedLinkUrl): UUID {
        linkRepository.findByCanonicalUrl(address.canonicalUrl)?.id?.let { return it }
        val id = linkRepository.findByUrl(address.url)?.id
        if (id != null && linkRepository.fillCanonicalUrlIfAbsent(id, address.canonicalUrl)) return id
        return checkNotNull(linkRepository.findByCanonicalUrl(address.canonicalUrl)?.id)
    }

    private fun initialTitle(address: NormalizedLinkUrl): String {
        val path = address.canonicalUrl.removePrefix("https://").substringBefore('?').substringAfter('/', "")
        val title = UriUtils.decode(path.substringAfterLast('/'), Charsets.UTF_8).replace("\u0000", "")
        return title.ifEmpty { address.url.substringAfter("://").takeWhile { it !in "/:?#" } }
            .take(Link.TITLE_MAX_LENGTH).dropLastWhile { it.isHighSurrogate() }
    }

    private data class Registration(val id: UUID, val created: Boolean)

    private companion object {
        const val DAILY_REGISTRATION_LIMIT = 50
    }
}
