package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.application.MessageReplyWriteService
import com.techtaurant.mainserver.message.application.MessageWriteService
import com.techtaurant.mainserver.message.dto.CreateMessageReplyRequest
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

private const val MASKED_MENTION = "차단한 사용자"

@DisplayName("차단한 사람을 가리키는 언급 가리기 통합 테스트")
class MessageBannedMentionMaskingIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageWriteService: MessageWriteService

    @Autowired
    private lateinit var messageReplyWriteService: MessageReplyWriteService

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private lateinit var author: User
    private lateinit var viewer: User
    private lateinit var hana: User
    private lateinit var minjun: User

    // 언급은 쓸 때 있는 사용자만 저장하므로 메시지보다 먼저 만든다.
    @BeforeEach
    fun saveUsers() {
        author = saveUser("author")
        viewer = saveUser("viewer")
        hana = saveUser("hana")
        minjun = saveUser("minjun")
    }

    @Test
    @DisplayName("내가 쓴 메시지든 남이 쓴 메시지든 차단한 사람의 언급만 본문과 이어 쓴 문단에서 모두 가려지고, 언급 목록에서도 빠진다")
    fun getMessage_bannedUserMentioned_masksOnlyThatUserEverywhere() {
        // Given
        val otherMentions = listOf(saveUser("hana2"), minjun).map { mentionOf(it) }
        val untouchedText = "@Minjun @hana2 @nobody https://example.com/@hana"
        val messageId = saveMessage("@hana 님, @Hana님! $untouchedText", "둘째 문단", "@HANA (@hana)@hana@minjun $untouchedText")
        listOf(author, viewer).forEach { ban(it, hana) }

        // When
        val messages = listOf(author, viewer).map { getMessage(messageId, it) }

        // Then
        messages.forEach {
            assertThat(it.contents()).containsExactly(
                "$MASKED_MENTION 님, ${MASKED_MENTION}님! $untouchedText",
                "둘째 문단",
                "$MASKED_MENTION ($MASKED_MENTION)$MASKED_MENTION@minjun $untouchedText",
            )
            assertThat(it["mentions"]).isEqualTo(otherMentions)
        }
    }

    @Test
    @DisplayName("언급은 차단한 나에게만 가려지고 차단을 풀면 다시 보이며, 언급된 사람이 차단한 사람에게도 저장된 값에도 그대로 남는다")
    fun getMessage_banAddedThenRemoved_masksOnlyForViewerWhileBanned() {
        // Given
        val messageId = saveMessage("@hana 보세요", "@minjun 님과 @hana 님")
        val originalMessage = getMessage(messageId, viewer)
        val savedRows = findSavedRows()
        val viewerBan = ban(viewer, hana)
        ban(hana, minjun)

        // When
        val maskedMessage = getMessage(messageId, viewer)
        val otherMessages = listOf(author, minjun, null).map { getMessage(messageId, it) }
        userBanRepository.delete(viewerBan)
        val messageAfterUnban = getMessage(messageId, viewer)

        // Then
        assertThat(maskedMessage.contents()).containsExactly("$MASKED_MENTION 보세요", "@minjun 님과 $MASKED_MENTION 님")
        assertThat(otherMessages + messageAfterUnban).containsOnly(originalMessage)
        assertThat(originalMessage["mentions"]).isEqualTo(listOf(mentionOf(hana), mentionOf(minjun)))
        assertThat(findSavedRows()).isEqualTo(savedRows)
    }

    @Test
    @DisplayName("차단한 사람이 아이디를 바꾸고 다른 사람이 옛 아이디를 써도, 메시지마다 쓸 때 언급된 사람을 보고 가린다")
    fun getMessage_bannedUserChangedHandle_masksByMentionedUser() {
        // Given
        val oldMessageId = saveMessage("@hana 보세요")
        userRepository.save(hana.apply { handle = "hana.new" })
        val newHana = saveUser("hana")
        val newMessageId = saveMessage("@hana 님과 @hana.new 님")
        ban(viewer, hana)

        // When
        val (oldMessage, newMessage) = listOf(oldMessageId, newMessageId).map { getMessage(it, viewer) }

        // Then
        assertThat(oldMessage.contents()).containsExactly("$MASKED_MENTION 보세요")
        assertThat(oldMessage["mentions"]).isEqualTo(emptyList<Any>())
        assertThat(newMessage.contents()).containsExactly("@hana 님과 $MASKED_MENTION 님")
        assertThat(newMessage["mentions"]).isEqualTo(listOf(mentionOf(newHana)))
    }

    // 주소가 끝나는 자리를 정하는 규칙이 바뀌기 전에는 아래 세 모양의 언급을 저장하지 않았다.
    @Test
    @DisplayName("언급이 저장되지 않은 예전 메시지는 그대로 보이고, 다른 문단의 언급이 저장된 예전 메시지는 주소 바로 뒤의 아이디도 모두 가려진다")
    fun getMessage_messageBeforeUrlRuleChange_masksOnlyWithSavedMention() {
        // Given
        val textsBeforeMention = listOf("(https://example.com/a)", "https://example.com\uFEFF", "\u201Chttps://example.com/a\u201D")
        val contents = textsBeforeMention.map { "$it@hana" }
        val messageIdWithoutMention = messageRepository.saveRootMessage(rootMessage(contents), emptyList()).id
        val messageIdWithMention = saveMessage(*contents.toTypedArray(), "@hana 보세요")
        ban(viewer, hana)

        // When
        val messageWithoutMention = getMessage(messageIdWithoutMention, viewer)
        val messageWithMention = getMessage(messageIdWithMention, viewer)

        // Then
        assertThat(messageWithoutMention.contents()).isEqualTo(contents)
        assertThat(messageWithMention.contents()).isEqualTo(textsBeforeMention.map { "$it$MASKED_MENTION" } + "$MASKED_MENTION 보세요")
    }

    @Test
    @DisplayName("답글 목록에서도 차단한 사람의 언급이 가려지고, 가릴 답글이 1개여도 20개여도 SQL 수가 같다")
    fun getMessageReplies_moreBannedMentions_masksWithSameStatementCount() {
        // Given
        val messageIdByReplyCount = listOf(1, 20).associateWith { jdbcTemplate.insertTestMessage(author) }
        val request = CreateMessageReplyRequest("@hana 님과 @minjun 님")
        messageIdByReplyCount.forEach { (replyCount, messageId) ->
            repeat(replyCount) { messageReplyWriteService.createReply(author.id!!, messageId, request) }
        }
        ban(viewer, hana)

        // When
        val statementCounts =
            messageIdByReplyCount.map { (replyCount, messageId) ->
                var replies = emptyList<Map<String, Any?>>()
                val statementCount = sqlStatementCounter.countStatements { replies = getData("$messageId/replies", viewer, "data.content") }
                assertThat(replies.map { it["content"] to it["mentions"] })
                    .hasSize(replyCount)
                    .containsOnly("$MASKED_MENTION 님과 @minjun 님" to listOf(mentionOf(minjun)))
                statementCount
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    private fun saveMessage(vararg contents: String): UUID? =
        messageWriteService.saveRootMessage(rootMessage(contents.toList()), emptyList()).id

    private fun rootMessage(contents: List<String>): Message =
        Message(MessageKind.MESSAGE, author.id!!, contents.first(), continuedContents = contents.drop(1))

    private fun getMessage(
        messageId: UUID?,
        reader: User?,
    ): Map<String, Any?> = getData("$messageId", reader, "data")

    private fun <T> getData(
        messagePath: String,
        reader: User?,
        dataPath: String,
    ): T =
        jwtTokenProvider.requestAs(reader).get("/open-api/messages/$messagePath")
            .then().statusCode(HttpStatus.OK.value()).extract().path(dataPath)

    private fun Map<String, Any?>.contents(): List<Any?> = listOf(this["content"]) + this["continuedContents"] as List<*>

    private fun mentionOf(user: User): Map<String, String?> = mapOf("userId" to user.id.toString(), "handle" to user.handle)

    private fun saveUser(handle: String): User = userRepository.save(userRepository.saveTestUser().apply { this.handle = handle })

    private fun ban(
        user: User,
        bannedUser: User,
    ): UserBan = userBanRepository.save(UserBan(user, bannedUser))

    private fun findSavedRows(): List<String> =
        jdbcTemplate.queryForList("SELECT m::text FROM messages m UNION ALL SELECT mm::text FROM message_mentions mm", String::class.java)
}
