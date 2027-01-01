package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.base.awaitRequestWaitingForThisTransaction
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.link.application.LinkCanonicalUrlBackfillService
import com.techtaurant.mainserver.link.dto.LinkSummaryResponse
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.message.application.MessageCreatedEvent
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.application.MessageWriteService
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.requestWhileLocked
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.hasItem
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.event.ApplicationEvents
import org.springframework.test.context.event.RecordApplicationEvents
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RecordApplicationEvents
@DisplayName("메시지와 답글의 링크 공유")
class MessageLinkIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var bans: UserBanRepository

    @Autowired private lateinit var links: LinkRepository

    @Autowired private lateinit var userLinks: UserLinkRepository

    @Autowired private lateinit var backfill: LinkCanonicalUrlBackfillService

    @Autowired private lateinit var transactionTemplate: TransactionTemplate

    @Autowired private lateinit var posts: PostRepository

    @Autowired private lateinit var tags: TagRepository

    @Autowired private lateinit var messages: MessageRepository

    @Autowired private lateinit var writer: MessageWriteService

    @Autowired private lateinit var assembler: MessageResponseAssembler

    @Autowired private lateinit var jwt: JwtTokenProvider

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var sql: SqlStatementCounter

    private val author by lazy { users.saveTestUser() }
    private val roomIds by lazy { listOf(tags.saveTestRoom().id!!) }
    private val link by lazy { saveLink() }

    @Test
    @DisplayName("본문 없이 링크만 공유하면 제목과 정규 주소, 대화 수를 받고 빈 문단은 무시한다")
    fun createMessage_linkOnly_returnsLinkCard() {
        // Given
        val request = mapOf("roomIds" to roomIds, "content" to "", "linkId" to link.id)

        // When
        val response = send(request)

        // Then
        val card = mapOf("id" to link.id.toString(), "title" to link.title, "canonicalUrl" to link.canonicalUrl, "conversationCount" to 1)
        response.statusCode(201).body("data.kind", equalTo("LINK")).body("data.link", equalTo(card))
        val id = UUID.fromString(response.extract().path("data.id"))
        assertThat(messages.findById(id)?.linkId).isEqualTo(link.id)
        send(request + ("continuedContents" to listOf("  "))).statusCode(201).body("data.link.conversationCount", equalTo(2))
    }

    @Test
    @DisplayName("링크만 붙인 답글도 답글로 남고 작성자를 차단하면 링크가 가려진다")
    fun createReply_linkOnly_masksLinkForBanningViewer() {
        // Given
        val viewer = users.saveTestUser()
        val root = messages.saveRootMessage(Message(MessageKind.MESSAGE, viewer.id!!, "질문"), roomIds)
        bans.save(UserBan(viewer, author))

        // When
        val response = send(mapOf("content" to "", "linkId" to link.id), root.id)

        // Then
        response.statusCode(201).body("data.kind", equalTo("REPLY")).body("data.link.id", equalTo(link.id.toString()))
            .body("data.link.conversationCount", equalTo(2))
        val id = response.extract().path<String>("data.id")
        assertThat(messages.findById(UUID.fromString(id))?.linkId).isEqualTo(link.id)
        val masked = jwt.requestAs(viewer).get("/open-api/messages/$id").then().statusCode(200).extract().path<Map<String, Any?>>("data")
        assertThat(masked).containsEntry("isBanned", true).containsEntry("link", null)
    }

    @Test
    @DisplayName("한 대화에서 링크를 여러 번 붙여도 한 번만 세고 답글에만 붙인 대화도 모두 센다")
    fun getMessage_repeatedLinkAndReplyOnlyLink_countsFiveMessages() {
        // Given
        val first = share(link)
        reply(first, link.id)
        reply(first)
        val second = messages.saveRootMessage(Message(MessageKind.MESSAGE, author.id!!, "질문"), roomIds)
        reply(second, link.id)

        // When
        val card = jwt.requestAs(null).get("/open-api/messages/{id}", first.id).then()
        val lookup = lookupLink()

        // Then
        assertAll(
            { card.statusCode(200).body("data.link.conversationCount", equalTo(5)) },
            { lookup.statusCode(200).body("data.link.conversationCount", equalTo(5)) },
        )
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @DisplayName("중간 답글과 그 아래를 지우면 같은 링크가 남아 있는 대화만 남은 메시지 수로 센다")
    fun lookupLink_deletedReplySubtree_countsOnlySurvivingMentions(keepsLink: Boolean) {
        // Given
        val root = messages.saveRootMessage(Message(MessageKind.MESSAGE, author.id!!, "질문"), roomIds)
        val first = reply(root, if (keepsLink) link.id else null)
        val middle = reply(first, link.id)
        val last = reply(middle, link.id)
        val before = lookupLink()

        // When
        jdbc.update("UPDATE messages SET deleted_at_utc = now() WHERE id IN (?, ?)", middle.id, last.id)
        jdbc.update("UPDATE messages SET reply_count = reply_count - 2 WHERE id IN (?, ?)", root.id, first.id)
        val after = lookupLink()

        // Then
        assertAll(
            { before.statusCode(200).body("data.link.conversationCount", equalTo(4)) },
            { after.statusCode(200).body("data.link.conversationCount", equalTo(if (keepsLink) 2 else 0)) },
        )
    }

    @Test
    @DisplayName("비공개 글의 답글과 지운 공유는 빼고 내가 차단한 사람의 공개 공유는 대화 수에 넣는다")
    fun getMessage_privatePostAndBannedAuthor_countsOnlyPublicConversations() {
        // Given
        val hidden = posts.save(Post("비공개", "본문", author, status = PostStatusEnum.PRIVATE))
        reply(messages.saveRootMessage(Message(MessageKind.POST, author.id!!, "", postId = hidden.id), roomIds), link.id)
        val banned = users.saveTestUser()
        bans.save(UserBan(author, banned))
        messages.saveRootMessage(Message(MessageKind.LINK, banned.id!!, "", linkId = link.id), roomIds)
        repeat(3) { share(link, deletedAt = Instant.now()) }
        val visible = share(link)

        // When
        val response = jwt.requestAs(author).get("/open-api/messages/{id}", visible.id)

        // Then
        response.then().statusCode(200).body("data.link.conversationCount", equalTo(2))
    }

    @Test
    @DisplayName("링크에 이어 쓴 문단이 있거나 링크가 없으면 메시지와 답글을 저장하지 않는다")
    fun createMessage_continuedTextOrMissingLink_rejectsWithoutSaving() {
        // Given
        val root = share(link)
        val missing = mapOf("content" to "한마디", "linkId" to UUID.randomUUID())

        // When
        val continued = send(mapOf("roomIds" to roomIds, "content" to "", "linkId" to link.id, "continuedContents" to listOf(" ", "문단")))
        val message = send(missing + ("roomIds" to roomIds))
        val reply = send(missing, root.id)

        // Then
        assertAll(
            { continued.statusCode(400).body("status", equalTo(11005)) },
            { message.statusCode(404).body("status", equalTo(6001)) },
            { reply.statusCode(404).body("status", equalTo(6001)) },
            { assertThat(messageIds()).containsExactly(root.id) },
            { assertThat(messages.findById(root.id!!)?.replyCount).isZero() },
        )
    }

    @Test
    @DisplayName("서로 다른 링크 카드 20개를 조립해도 한 개를 조립할 때와 조회 횟수가 같다")
    fun assemble_twentyLinks_usesSameQueryCountAsOne() {
        // Given
        val roots = List(20) { share(saveLink()) }

        // When
        val one = sql.countStatements { assembler.assemble(roots.take(1), null) }
        lateinit var cards: List<LinkSummaryResponse?>
        val many = sql.countStatements { cards = assembler.assemble(roots, null).map { it.link } }

        // Then
        assertThat(many).isEqualTo(one)
        assertThat(cards.map { it?.id }).isEqualTo(roots.map { it.linkId })
        assertThat(cards.map { it?.conversationCount }).containsOnly(1L)
    }

    @Test
    @DisplayName("두 방에 같은 링크 메시지 하나를 올리고 없는 방이 섞이면 아무것도 더 저장하지 않는다")
    fun createLinkMessage_twoRoomsAndMissingRoom_savesOnlyOneMessage(
        @Autowired events: ApplicationEvents,
    ) {
        // Given
        val rooms = roomIds + tags.saveTestRoom("Java").id!!

        // When
        val id = writer.createLinkMessage(author.id!!, link.id!!, rooms, " 한마디 ")
        val created = events.stream(MessageCreatedEvent::class.java).toList()
        events.clear()
        val error = assertThrows<ApiException> { writer.createLinkMessage(author.id!!, link.id!!, roomIds + UUID.randomUUID(), "") }

        // Then
        assertThat(created).containsExactly(MessageCreatedEvent(id))
        assertThat(events.stream(MessageCreatedEvent::class.java).toList()).isEmpty()
        assertThat(error.status.getHttpStatusCode()).isEqualTo(400)
        assertThat(error.status.getCustomStatusCode()).isEqualTo(11006)
        assertThat(messageIds()).containsExactly(id)
        val message = messages.findById(id)!!
        assertThat(message.kind).isEqualTo(MessageKind.LINK)
        assertThat(message.linkId).isEqualTo(link.id)
        assertThat(message.content).isEqualTo("한마디")
        assertThat(messages.findRoomsByMessageIds(listOf(id)).getValue(id).map { it.id }).isEqualTo(rooms)
    }

    @Test
    @DisplayName("메시지와 답글 작성 문서에 이어쓰기와 없는 링크 오류가 나온다")
    fun apiDocs_messageAndReply_documentsLinkErrors() {
        // Given
        val paths = listOf("/api/messages", "/api/messages/{messageId}/replies")

        // When
        val docs = jwt.requestAs(null).get("/v3/api-docs").then().statusCode(200)

        // Then
        for (path in paths) {
            for ((http, code) in listOf(400 to 11005, 404 to 6001)) {
                docs.body(
                    "paths.'$path'.post.responses.'$http'.content.'application/json'.examples.collect { it.value.value }",
                    hasItem(hasEntry("status", code)),
                )
            }
        }
    }

    @ParameterizedTest(name = "답글 작성 여부 {0}")
    @ValueSource(booleans = [false, true])
    @DisplayName("회사 삭제와 겹쳐도 먼저 저장한 메시지나 답글과 그 링크는 남는다")
    fun deleteCompany_messageSavedFirst_preservesLinkedMessage(isReply: Boolean) {
        // Given
        val companyId = collectLink()
        val admin = users.save(users.saveTestUser().apply { role = UserRole.ADMIN })
        val parent = if (isReply) replyToRoot() else null

        // When
        val (created, deleted) =
            jdbc.requestWhileLocked(
                "SELECT id FROM links WHERE id = '${link.id}' FOR UPDATE",
                { sendLink(parent) },
                { jwt.requestAs(admin).delete("/admin/companies/{id}", companyId).then() },
            )

        // Then
        created.statusCode(201).body("data.link.id", equalTo(link.id.toString()))
        deleted.statusCode(204)
        val saved = messages.findById(UUID.fromString(created.extract().path("data.id")))!!
        assertThat(saved.linkId).isEqualTo(link.id)
        assertThat(saved.parentMessageId).isEqualTo(parent?.id)
        assertThat(links.existsById(link.id!!)).isTrue()
        assertThat(users.existsById(companyId)).isFalse()
    }

    @ParameterizedTest(name = "답글 작성 여부 {0}")
    @ValueSource(booleans = [false, true])
    @DisplayName("회사와 함께 링크가 먼저 지워지면 없는 링크로 응답하고 메시지와 답글 수를 그대로 둔다")
    fun createMessage_linkDeletedFirst_returnsLinkNotFoundWithoutSaving(isReply: Boolean) {
        // Given
        val companyId = collectLink()
        val admin = users.save(users.saveTestUser().apply { role = UserRole.ADMIN })
        val parent = if (isReply) replyToRoot() else null
        val before = messageIds()

        // When
        val (deleted, rejected) =
            jdbc.requestWhileLocked(
                "SELECT id FROM links WHERE id = '${link.id}' FOR UPDATE",
                { jwt.requestAs(admin).delete("/admin/companies/{id}", companyId).then() },
                { sendLink(parent) },
            )

        // Then
        deleted.statusCode(204)
        assertThat(links.existsById(link.id!!)).isFalse()
        assertThat(messageIds()).containsExactlyInAnyOrderElementsOf(before)
        if (parent != null) {
            assertThat(messages.findById(parent.rootMessageId!!)?.replyCount).isEqualTo(1L)
            assertThat(messages.findById(parent.id!!)?.replyCount).isZero()
        }
        rejected.statusCode(404).body("status", equalTo(6001))
    }

    @ParameterizedTest(name = "답글 작성 여부 {0}")
    @ValueSource(booleans = [false, true])
    @DisplayName("링크 병합이 먼저 끝나면 사라진 링크로는 메시지나 답글을 저장하지 않는다")
    fun createMessage_linkMergedFirst_returnsLinkNotFoundWithoutSaving(isReply: Boolean) {
        // Given
        val duplicate = saveDuplicateLink()
        val parent = if (isReply) replyToRoot() else null
        val before = messageIds()

        // When
        val request =
            transactionTemplate.execute {
                backfill.backfill()
                assertThat(links.existsById(duplicate.id!!)).isFalse()
                val pending = CompletableFuture.supplyAsync { sendLink(parent, duplicate) }
                jdbc.awaitRequestWaitingForThisTransaction(pending)
                assertThat(pending.isDone).isFalse()
                pending
            }!!
        val rejected = request.get(30, TimeUnit.SECONDS)

        // Then
        assertThat(links.existsById(link.id!!)).isTrue()
        assertThat(links.existsById(duplicate.id!!)).isFalse()
        assertThat(messageIds()).containsExactlyInAnyOrderElementsOf(before)
        if (parent != null) {
            assertThat(messages.findById(parent.rootMessageId!!)?.replyCount).isEqualTo(1L)
            assertThat(messages.findById(parent.id!!)?.replyCount).isZero()
        }
        rejected.statusCode(404).body("status", equalTo(6001))
    }

    @Test
    @DisplayName("병합 전에 저장한 메시지와 답글은 병합 뒤 남은 링크를 가리킨다")
    fun backfill_messageAndReplySavedFirst_movesBothToKeptLink() {
        // Given
        val duplicate = saveDuplicateLink()
        val rootId = UUID.fromString(sendLink(null, duplicate).statusCode(201).extract().path("data.id"))
        val replyId = UUID.fromString(sendLink(messages.findById(rootId)!!, duplicate).statusCode(201).extract().path("data.id"))
        val ids = listOf(rootId, replyId)
        assertThat(messages.findByIds(ids).map { it.linkId }).containsExactly(duplicate.id, duplicate.id)

        // When
        backfill.backfill()

        // Then
        assertThat(links.existsById(duplicate.id!!)).isFalse()
        assertThat(messages.findByIds(ids).map { it.linkId }).containsExactly(link.id, link.id)
        assertThat(messages.findById(rootId)?.replyCount).isEqualTo(1L)
        assertThat(messages.findById(replyId)?.parentMessageId).isEqualTo(rootId)
    }

    private fun saveDuplicateLink() = links.save(Link("중복 문서", link.canonicalUrl!!, "요약"))

    private fun collectLink(): UUID {
        val company = users.save(users.saveTestUser().apply { role = UserRole.COMPANY })
        userLinks.insertIfAbsent(UUID.randomUUID(), company.id!!, link.id!!)
        return company.id!!
    }

    private fun replyToRoot() = reply(messages.saveRootMessage(Message(MessageKind.MESSAGE, author.id!!, "질문"), roomIds))

    private fun sendLink(
        parent: Message?,
        target: Link = link,
    ) = if (parent == null) {
        send(mapOf("content" to "", "linkId" to target.id, "roomIds" to roomIds))
    } else {
        send(mapOf("content" to "", "linkId" to target.id), parent.id)
    }

    private fun saveLink(): Link {
        val path = UUID.randomUUID()
        return links.save(
            Link("문서", "https://www.example.com/$path/", "요약", canonicalUrl = "https://example.com/$path"),
        )
    }

    private fun share(
        link: Link,
        deletedAt: Instant? = null,
    ) = messages.saveRootMessage(Message(MessageKind.LINK, author.id!!, "", linkId = link.id, deletedAt = deletedAt), roomIds)

    private fun reply(
        parent: Message,
        linkId: UUID? = null,
    ): Message {
        val rootId = parent.rootMessageId ?: parent.id!!
        messages.incrementRootReplyCount(rootId)
        messages.incrementAncestorReplyCounts(parent.id!!, rootId)
        return messages.saveReply(
            Message(MessageKind.REPLY, author.id!!, "답글", parentMessageId = parent.id, rootMessageId = rootId, linkId = linkId),
        )
    }

    private fun lookupLink() = jwt.requestAs(null).queryParam("url", link.canonicalUrl!!).get("/open-api/links/lookup").then()

    private fun send(
        body: Map<String, Any?>,
        parent: UUID? = null,
    ) = jwt.requestAs(author).contentType(ContentType.JSON).body(body)
        .post(if (parent == null) "/api/messages" else "/api/messages/$parent/replies").then()

    private fun messageIds() = jdbc.queryForList("SELECT id FROM messages", UUID::class.java)
}
