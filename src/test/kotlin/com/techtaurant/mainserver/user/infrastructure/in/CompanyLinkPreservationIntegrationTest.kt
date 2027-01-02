package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

@DisplayName("회사 삭제 시 메시지에 연결된 링크 보존")
class CompanyLinkPreservationIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var links: LinkRepository

    @Autowired private lateinit var userLinks: UserLinkRepository

    @Autowired private lateinit var tags: TagRepository

    @Autowired private lateinit var posts: PostRepository

    @Autowired private lateinit var messages: MessageRepository

    @Autowired private lateinit var jwt: JwtTokenProvider

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var transactionManager: PlatformTransactionManager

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

    @Test
    @DisplayName("회사가 쓴 메시지와 답글에만 붙은 링크는 회사와 함께 지워진다")
    fun deleteCompany_onlyCompanySharesLinks_deletesLinks() {
        // Given
        val company = users.save(users.saveTestUser().apply { role = UserRole.COMPANY })
        val admin = users.save(users.saveTestUser().apply { role = UserRole.ADMIN })
        val replyLink = saveLink()
        listOf(link, replyLink).forEach { userLinks.insertIfAbsent(UUID.randomUUID(), company.id!!, it.id!!) }
        val root = jdbc.insertTestMessage(author)
        val shared = messages.saveRootMessage(Message(MessageKind.LINK, company.id!!, "", linkId = link.id), roomIds)
        val reply = replyWithLink(company.id!!, root, root, replyLink.id!!)

        // When
        val response = jwt.requestAs(admin).delete("/admin/companies/{id}", company.id)

        // Then
        response.then().statusCode(204)
        assertThat(messages.findByIds(listOf(shared.id!!, reply.id!!, root)).map { it.id }).containsExactly(root)
        assertThat(links.findAll()).isEmpty()
    }

    enum class CompanyMessage { POST, ROOT, REPLY }

    enum class IndependentReference { NONE, ACTIVE, DELETED }

    @ParameterizedTest(name = "회사가 쓴 글이나 메시지 {0}, 다른 대화의 참조 {1}")
    @CsvSource(
        "POST, NONE",
        "POST, ACTIVE",
        "POST, DELETED",
        "ROOT, NONE",
        "ROOT, ACTIVE",
        "ROOT, DELETED",
        "REPLY, NONE",
        "REPLY, ACTIVE",
        "REPLY, DELETED",
    )
    @DisplayName("회사 메시지 아래 타인의 답글에 붙은 링크는 다른 대화에도 참조가 있을 때만 남는다")
    fun deleteCompany_otherUsersReplyUnderCompanyMessage_keepsOnlyIndependentReferences(
        companyMessage: CompanyMessage,
        reference: IndependentReference,
    ) {
        // Given
        val company = users.save(users.saveTestUser().apply { role = UserRole.COMPANY })
        val admin = users.save(users.saveTestUser().apply { role = UserRole.ADMIN })
        userLinks.insertIfAbsent(UUID.randomUUID(), company.id!!, link.id!!)
        val root =
            when (companyMessage) {
                CompanyMessage.POST -> {
                    val post = posts.save(Post("회사 글", "본문", company))
                    messages.saveRootMessage(Message(MessageKind.POST, company.id!!, "", postId = post.id), roomIds).id!!
                }
                CompanyMessage.ROOT -> jdbc.insertTestMessage(company)
                CompanyMessage.REPLY -> jdbc.insertTestMessage(author)
            }
        val parent =
            when (companyMessage) {
                CompanyMessage.POST -> jdbc.insertTestMessage(author, root)
                CompanyMessage.ROOT -> root
                CompanyMessage.REPLY -> jdbc.insertTestMessage(company, root)
            }
        val reply = replyWithLink(author.id!!, parent, root, link.id!!)
        val independent =
            when (reference) {
                IndependentReference.NONE -> null
                IndependentReference.ACTIVE -> share(link)
                IndependentReference.DELETED -> share(link, deletedAt = Instant.now())
            }

        // When
        val response = jwt.requestAs(admin).delete("/admin/companies/{id}", company.id)

        // Then
        response.then().statusCode(204)
        assertThat(messages.findById(reply.id!!)).isNull()
        assertThat(messages.findById(root) != null).isEqualTo(companyMessage == CompanyMessage.REPLY)
        assertThat(links.findById(link.id!!).isPresent).isEqualTo(independent != null)
        if (independent != null) assertThat(messages.findById(independent.id!!)?.linkId).isEqualTo(link.id)
    }

    @Test
    @DisplayName("삭제 후보의 참조를 확인한 트랜잭션이 끝나야 다른 트랜잭션이 링크를 새로 참조할 수 있다")
    fun findIdsReferencedByMessages_untilCommit_blocksNewReferences() {
        // Given
        val candidateId = link.id!!
        val otherId = saveLink().id!!
        val otherTransaction =
            TransactionTemplate(transactionManager).apply {
                propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW
            }

        fun availableLinks() =
            otherTransaction.execute {
                jdbc.queryForList("SELECT id FROM links FOR KEY SHARE SKIP LOCKED", UUID::class.java)
            }

        // When
        val availableDuringCheck =
            TransactionTemplate(transactionManager).execute {
                links.findIdsReferencedByMessages(listOf(candidateId))
                availableLinks()
            }

        // Then
        assertThat(availableDuringCheck).containsExactly(otherId)
        assertThat(availableLinks()).containsExactlyInAnyOrder(candidateId, otherId)
    }

    private fun replyWithLink(
        authorId: UUID,
        parentId: UUID,
        rootId: UUID,
        linkId: UUID,
    ) = messages.saveReply(Message(MessageKind.REPLY, authorId, "", parentMessageId = parentId, rootMessageId = rootId, linkId = linkId))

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
