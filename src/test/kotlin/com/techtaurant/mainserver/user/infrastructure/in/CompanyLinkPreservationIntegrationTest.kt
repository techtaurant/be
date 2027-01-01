package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.util.UUID

@DisplayName("회사 삭제 시 메시지에 연결된 링크 보존")
class CompanyLinkPreservationIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var links: LinkRepository

    @Autowired private lateinit var userLinks: UserLinkRepository

    @Autowired private lateinit var tags: TagRepository

    @Autowired private lateinit var messages: MessageRepository

    @Autowired private lateinit var jwt: JwtTokenProvider

    private val author by lazy { users.saveTestUser() }
    private val roomIds by lazy { listOf(tags.saveTestRoom().id!!) }
    private val link by lazy { saveLink() }

    @Test
    @DisplayName("회사를 지워도 지운 메시지를 포함해 메시지가 가리키는 링크와 등록자가 있는 링크는 남는다")
    fun deleteCompany_linkedMessages_preservesReferencedLinks() {
        // Given
        val company = users.save(users.saveTestUser().apply { role = UserRole.COMPANY })
        val admin = users.save(users.saveTestUser().apply { role = UserRole.ADMIN })
        val active = share(link)
        val deleted = share(saveLink(), deletedAt = Instant.now())
        val unused = saveLink()
        val registered = saveLink(author.id)
        listOf(
            link.id,
            deleted.linkId,
            unused.id,
            registered.id,
        ).forEach { userLinks.insertIfAbsent(UUID.randomUUID(), company.id!!, it!!) }

        // When
        val response = jwt.requestAs(admin).delete("/admin/companies/{id}", company.id)

        // Then
        response.then().statusCode(204)
        assertThat(links.findAll().map { it.id }).containsExactlyInAnyOrder(link.id, deleted.linkId, registered.id)
        assertThat(messages.findById(active.id!!)?.linkId).isEqualTo(link.id)
        assertThat(messages.findById(deleted.id!!)?.linkId).isEqualTo(deleted.linkId)
        assertThat(userLinks.findAllByUserId(company.id!!)).isEmpty()
    }

    private fun saveLink(registrant: UUID? = null): Link {
        val path = UUID.randomUUID()
        return links.save(
            Link("문서", "https://www.example.com/$path/", "요약", canonicalUrl = "https://example.com/$path", registrantUserId = registrant),
        )
    }

    private fun share(
        link: Link,
        deletedAt: Instant? = null,
    ) = messages.saveRootMessage(Message(MessageKind.LINK, author.id!!, "", linkId = link.id, deletedAt = deletedAt), roomIds)
}
