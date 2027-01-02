package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.application.BannedUserMaskingService
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

@DisplayName("답글 목록 조회 통합 테스트")
class MessageReplyReadIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var messageResponseAssembler: MessageResponseAssembler

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var bannedUserMaskingService: BannedUserMaskingService

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val author by lazy { userRepository.saveTestUser() }
    private val viewer by lazy { userRepository.saveTestUser() }
    private val messageId by lazy { jdbcTemplate.insertTestMessage(author) }

    @Test
    @DisplayName("답글 25개를 10개씩 끝까지 읽으면 세 쪽이고 빠지거나 겹치는 답글이 없으며, 크기를 적지 않으면 20개가 온다")
    fun getMessageReplies_readToLastPage_returnsEveryReplyOnceInOrder() {
        // Given
        val replyIdsInOrder =
            (0..4).flatMap { thread ->
                val threadReplyId = saveReply(messageId, "답글", minute = thread)
                val nestedReplyIds = (13 downTo 10).map { minute -> saveReply(threadReplyId, "답글의 답글", minute) }
                listOf(threadReplyId) + nestedReplyIds.reversed()
            }

        // When
        val pages = mutableListOf(getReplies(messageId, size = 10))
        while (pages.last().path("data.hasNext") && pages.size < 5) {
            pages += getReplies(messageId, cursor = pages.last().path("data.nextCursor"), size = 10)
        }

        // Then
        val replyIdPages = replyIdsInOrder.map { it.toString() }.chunked(10)
        assertThat(pages.map { it.path<List<String>>("data.content.id") }).isEqualTo(replyIdPages)
        assertThat(pages.map { it.path<String?>("data.nextCursor") }).containsExactly(replyIdPages[0].last(), replyIdPages[1].last(), null)
        assertThat(pages.map { it.path<Int>("data.size") }).containsExactly(10, 10, 5)
        assertThat(contentsOf(getReplies(messageId))).hasSize(20)
    }

    @Test
    @DisplayName("커서가 가리키던 답글이나 그 위의 답글을 지워도 그다음 답글부터 이어지고, 지운 답글과 그 아래는 나오지 않는다")
    fun getMessageReplies_cursorReplyDeleted_continuesFromNextVisibleReply() {
        // Given
        val replyIds = saveConversation()
        deleteMessage(saveReply(messageId, "지운 마지막 답글", minute = 59))
        val firstPage = getReplies(messageId, size = 2)
        assertThat(contentsOf(firstPage)).containsExactly("A", "A-1")

        // When
        deleteMessage(replyIds.getValue("A-1"))

        // Then
        listOf(firstPage.path("data.nextCursor"), replyIds.getValue("A-1-가").toString()).forEach { cursor ->
            val nextPage = getReplies(messageId, cursor = cursor, size = 2)
            assertThat(contentsOf(nextPage)).containsExactly("A-2", "B")
            assertThat(nextPage.path<Boolean>("data.hasNext")).isFalse()
        }
        assertThat(contentsOf(getReplies(messageId))).containsExactly("A", "A-2", "B")
    }

    @Test
    @DisplayName("답글의 id로 읽으면 그 아래 답글만 오고, 아래 답글이 없으면 빈 쪽이 온다")
    fun getMessageReplies_replyId_returnsOnlyRepliesBelow() {
        // Given
        val replyIds = saveConversation()

        // When & Then
        assertThat(contentsOf(getReplies(replyIds.getValue("A")))).containsExactly("A-1", "A-1-가", "A-2")
        assertEmptyPage(getReplies(replyIds.getValue("B")))
    }

    @Test
    @DisplayName("내가 차단한 사람의 답글은 자리만 남고 내용과 쓴 사람이 가려지며, 로그인하지 않으면 그대로 보인다")
    fun getMessageReplies_replyOfBannedUser_masksOnlyForViewer() {
        // Given
        val bannedUser = userRepository.save(userRepository.saveTestUser().apply { profileImageUrl = "https://example.com/banned.jpg" })
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val bannedReplyId = saveReply(messageId, "가릴 글자", minute = 0, author = bannedUser)
        val childReplyId = saveReply(bannedReplyId, "아래 답글", minute = 1)
        saveReply(childReplyId, "그 아래 답글", minute = 2)

        // When
        val page = getReplies(messageId, size = 2, user = viewer)
        val lastPage = getReplies(messageId, cursor = page.path("data.nextCursor"), user = viewer)
        val bannedReply = get("/open-api/messages/$bannedReplyId", viewer).body("data.isBanned", equalTo(true)).extract()
        val anonymousPage = getReplies(messageId)

        // Then
        val maskedName = bannedUserMaskingService.maskAuthorName(bannedUser.id!!)
        assertThat(page.path<Map<String, Any?>>("data.content[0].author"))
            .containsEntry("id", bannedUserMaskingService.maskAuthorId(bannedUser.id!!).toString())
            .containsEntry("name", maskedName)
            .containsEntry("handle", maskedName)
            .containsEntry("profileImageUrl", null)
            .containsEntry("isAgent", false)
        assertThat(page.path<Map<String, Any?>>("data.content[0]"))
            .containsEntry("id", bannedReplyId.toString())
            .containsEntry("parentMessageId", messageId.toString())
            .containsEntry("likeCount", 3)
        assertThat(page.path<List<Boolean>>("data.content.isBanned")).containsExactly(true, false)
        assertThat(contentsOf(page)).containsExactly("", "아래 답글")
        assertThat(page.path<Map<String, Any?>>("data.content[1]")).containsEntry("parentAuthor", null)
        assertThat(lastPage.path<List<String>>("data.content.parentAuthor.id")).containsExactly(author.id.toString())
        assertThat(anonymousPage.path<List<Boolean>>("data.content.isBanned")).containsExactly(false, false, false)

        val originalTexts = with(bannedUser) { arrayOf("가릴 글자", name, handle, id.toString(), profileImageUrl) }
        listOf(page, lastPage, bannedReply).forEach { assertThat(it.asString()).doesNotContain(*originalTexts) }
        assertThat(anonymousPage.asString()).contains(*originalTexts)
    }

    // 답글의 이어 쓴 문단은 DB 제약이 막아 저장할 수 없으므로 조립에 바로 넘긴다.
    @Test
    @DisplayName("내가 차단한 사람의 답글은 이어 쓴 문단도 빈 배열로 가려지며, 로그인하지 않으면 그대로 보인다")
    fun assemble_continuedContentsOfBannedUser_masksOnlyForViewer() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val continuedContents = listOf("가릴 둘째 문단")
        val reply =
            Message(MessageKind.REPLY, bannedUser.id!!, "가릴 글자", continuedContents, parentMessageId = messageId, rootMessageId = messageId)
        reply.id = UUID.randomUUID()

        // When & Then
        assertThat(messageResponseAssembler.assemble(listOf(reply), viewer.id).single().continuedContents).isEmpty()
        assertThat(
            messageResponseAssembler.assemble(listOf(reply), viewerId = null).single().continuedContents,
        ).isEqualTo(continuedContents)
    }

    @Test
    @DisplayName("알 수 없는 커서에는 빈 쪽을, 지운 메시지에는 410을, 없거나 볼 수 없는 메시지에는 404를, 범위를 벗어난 크기에는 400을 받는다")
    fun getMessageReplies_invalidRequest_returnsEmptyPageOrError() {
        // Given
        saveReply(messageId, "답글", minute = 0)
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))

        // When & Then
        listOf("알 수 없는 커서", UUID.randomUUID().toString()).forEach { assertEmptyPage(getReplies(messageId, cursor = it)) }
        assertError(jdbcTemplate.insertTestMessage(author, deletedAt = Instant.now()), MessageStatus.MESSAGE_ALREADY_DELETED)
        assertError(UUID.randomUUID(), MessageStatus.MESSAGE_NOT_FOUND)
        assertError(jdbcTemplate.insertTestMessage(bannedUser), MessageStatus.MESSAGE_NOT_FOUND)
        listOf(0, 101).forEach { assertError(messageId, DefaultStatus.BAD_REQUEST, size = it) }
        assertThat(contentsOf(getReplies(messageId, size = 100))).hasSize(1)
    }

    @Test
    @DisplayName("서로 다른 사람이 단 답글이 1개여도 20개여도 SQL 수가 같다")
    fun getMessageReplies_moreReplies_keepsStatementCount() {
        // Given
        val reader = userRepository.saveTestUser()
        val threadReplyIdByReplyCount =
            listOf(1, 20).associateWith { replyCount ->
                val threadReplyId = saveReply(messageId, "답글", minute = 0)
                (1..replyCount).fold(threadReplyId) { parentId, minute -> saveReply(parentId, "답글", minute, userRepository.saveTestUser()) }
                threadReplyId
            }

        // When
        val statementCounts =
            threadReplyIdByReplyCount.map { (replyCount, threadReplyId) ->
                sqlStatementCounter.countStatements { assertThat(contentsOf(getReplies(threadReplyId, user = reader))).hasSize(replyCount) }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    // 맨 위 메시지 아래의 대화 순서는 A, A-1, A-1-가, A-2, B다. 쓴 시각의 순서와 다르다.
    private fun saveConversation(): Map<String, UUID> {
        val replyIdB = saveReply(messageId, "B", minute = 10)
        val replyIdA = saveReply(messageId, "A", minute = 0)
        val replyIdA2 = saveReply(replyIdA, "A-2", minute = 40)
        val replyIdA1 = saveReply(replyIdA, "A-1", minute = 20)
        val replyIdA1Child = saveReply(replyIdA1, "A-1-가", minute = 50)
        return mapOf("A" to replyIdA, "A-1" to replyIdA1, "A-1-가" to replyIdA1Child, "A-2" to replyIdA2, "B" to replyIdB)
    }

    private fun saveReply(
        parentMessageId: UUID,
        content: String,
        minute: Int,
        author: User = this.author,
    ): UUID {
        val reply =
            Message(
                kind = MessageKind.REPLY,
                authorId = author.id!!,
                content = content,
                parentMessageId = parentMessageId,
                rootMessageId = messageId,
                likeCount = 3,
                createdAt = Instant.parse("2026-12-01T10:00:00Z").plusSeconds(minute * 60L),
            )
        return messageRepository.saveReply(reply).id!!
    }

    private fun deleteMessage(messageId: UUID) {
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", messageId)
    }

    private fun getReplies(
        messageId: UUID,
        cursor: String? = null,
        size: Int? = null,
        user: User? = null,
    ): ExtractableResponse<Response> {
        val queryParams = listOfNotNull(cursor?.let { "cursor" to it }, size?.let { "size" to it }).toMap()
        return get("/open-api/messages/$messageId/replies", user, queryParams).statusCode(HttpStatus.OK.value()).extract()
    }

    private fun get(
        url: String,
        user: User?,
        queryParams: Map<String, Any> = emptyMap(),
    ): ValidatableResponse = jwtTokenProvider.requestAs(user).queryParams(queryParams).get(url).then()

    private fun contentsOf(page: ExtractableResponse<Response>): List<String> = page.path("data.content.content")

    private fun assertEmptyPage(page: ExtractableResponse<Response>) {
        assertThat(contentsOf(page)).isEmpty()
        assertThat(page.path<Map<String, Any?>>("data")).containsEntry("hasNext", false).containsEntry("nextCursor", null)
    }

    private fun assertError(
        messageId: UUID,
        status: StatusIfs,
        size: Int = 20,
    ) {
        get("/open-api/messages/$messageId/replies", viewer, mapOf("size" to size))
            .statusCode(status.getHttpStatusCode())
            .body("status", equalTo(status.getCustomStatusCode()))
    }
}
