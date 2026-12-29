package com.techtaurant.mainserver.message.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.application.MessageMentionWriteService
import com.techtaurant.mainserver.message.application.MessageResponseAssembler
import com.techtaurant.mainserver.message.application.MessageWriteService
import com.techtaurant.mainserver.message.dto.CreateMessageRequest
import com.techtaurant.mainserver.message.dto.MessageMentionResponse
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("메시지 언급 통합 테스트")
class MessageMentionIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageWriteService: MessageWriteService

    @Autowired
    private lateinit var messageMentionWriteService: MessageMentionWriteService

    @Autowired
    private lateinit var messageResponseAssembler: MessageResponseAssembler

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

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

    private val author by lazy { saveUser("author") }
    private val minjun by lazy { saveUser("minjun") }
    private val hana by lazy { saveUser("hana") }
    private val roomId by lazy { tagRepository.saveTestRoom().id!! }

    @Test
    @DisplayName("있는 아이디 둘과 없는 아이디를 쓰면 있는 두 사람만 언급되고, 주소 안의 아이디는 언급이 아니며, 다시 읽어도 같다")
    fun createMessage_knownAndUnknownHandles_returnsOnlyKnownUsers() {
        // Given
        val expectedMentions = listOf(mentionOf(minjun), mentionOf(hana))
        saveUser("seoyeon")

        // When
        val message = createMessage("@minjun 님, @nobody 님, @hana님! https://example.com/@seoyeon 보세요.")

        // Then
        assertThat(message.mentions()).containsExactlyInAnyOrderElementsOf(expectedMentions)
        assertThat(getMessage(message["id"]).mentions()).isEqualTo(message.mentions())
    }

    @Test
    @DisplayName("내 아이디를 대문자로 두 번 쓰면 나도 한 번 언급되고 아이디는 소문자다")
    fun createMessage_ownUppercaseHandleTwice_returnsLowercaseHandleOnce() {
        // When
        val message = createMessage("@${author.handle!!.uppercase()} 가 씁니다. @Author")

        // Then
        assertThat(message.mentions()).containsExactly(mentionOf(author))
    }

    @Test
    @DisplayName("이어 쓴 두 번째 문단에만 쓴 아이디도, 답글에 쓴 아이디도 언급되고, 답글을 다시 읽어도 같다")
    fun createMessage_handleInContinuedContentOrReply_returnsMention() {
        // Given
        val minjunMention = mentionOf(minjun)
        val hanaMention = mentionOf(hana)

        // When
        val message = createMessage("본문", continuedContents = listOf("둘째 문단", "셋째 문단은 @minjun 님께"))
        val reply = createReply(message["id"], "@hana 님 생각은요?")

        // Then
        assertThat(message.mentions()).containsExactly(minjunMention)
        assertThat(reply.mentions()).containsExactly(hanaMention)
        assertThat(getMessage(reply["id"]).mentions()).containsExactly(hanaMention)
    }

    @Test
    @DisplayName("본문에서 보이지 않는 공백으로, 이어 쓴 문단에서 바깥 괄호로 끝난 주소 바로 뒤에 쓴 아이디도 언급된다")
    fun createMessage_handleRightAfterUrl_returnsMention() {
        // Given
        val expectedMentions = listOf(mentionOf(minjun), mentionOf(hana))

        // When
        val message = createMessage("https://example.com\uFEFF@minjun", continuedContents = listOf("(https://example.com/a)@hana"))

        // Then
        assertThat(message.mentions()).containsExactlyInAnyOrderElementsOf(expectedMentions)
    }

    @Test
    @DisplayName("아무도 부르지 않은 메시지와, 답글에 단 답글은 언급이 null이 아니라 빈 배열이다")
    fun createMessage_noHandle_returnsEmptyMentions() {
        // When
        val message = createMessage("본문")
        val nestedReply = createReply(createReply(message["id"], "답글", writer = minjun)["id"], "답글의 답글")

        // Then
        listOf(message, getMessage(message["id"]), nestedReply, getMessage(nestedReply["id"])).forEach {
            assertThat(it.mentions()).isNotNull().isEmpty()
        }
    }

    @Test
    @DisplayName("언급된 사람이 아이디를 바꾸고 다른 사람이 그 아이디를 가져가도, 언급은 쓸 때의 사람과 아이디 그대로다")
    fun getMessage_mentionedUserChangedHandle_keepsUserAndWrittenHandle() {
        // Given
        val writtenMention = mentionOf(minjun)
        val message = createMessage("@minjun 체크포인트 간격부터 보세요")

        // When
        userRepository.save(minjun.apply { handle = "minjun.new" })
        saveUser("minjun")

        // Then
        assertThat(getMessage(message["id"]).mentions()).containsExactly(writtenMention)
    }

    @Test
    @DisplayName("내가 차단한 사람의 답글은 언급도 비우고, 다른 사람의 답글과 로그인하지 않은 화면에는 언급이 그대로 보인다")
    fun getMessageReplies_replyOfBannedUser_hidesMentionsOnlyForViewer() {
        // Given
        val hanaMention = listOf(mentionOf(hana))
        val messageId = createMessage("본문")["id"]
        listOf(minjun, saveUser("seoyeon")).forEach { createReply(messageId, "@hana 님 생각은요?", writer = it) }
        userBanRepository.save(UserBan(user = author, bannedUser = minjun))

        // When
        val viewerReplies = getReplies(messageId, viewer = author)
        val anonymousReplies = getReplies(messageId, viewer = null)

        // Then
        assertThat(viewerReplies.map { it["isBanned"] to it.mentions() })
            .containsExactlyInAnyOrder(true to emptyList<Any>(), false to hanaMention)
        assertThat(anonymousReplies.map { it["isBanned"] to it.mentions() }).containsExactly(false to hanaMention, false to hanaMention)
    }

    @Test
    @DisplayName("메시지의 종류와 관계없이 언급을 같은 트랜잭션에서 저장하고, 저장소로 바로 저장한 메시지의 언급은 저장하지 않는다")
    fun saveRootMessage_serviceOrRepository_savesMentionsOnlyThroughService() {
        // Given
        val content = "@${minjun.handle} 보세요"
        val linkId = linkRepository.save(Link(title = "링크", url = "https://example.com/link", summary = "요약")).id!!

        // When
        val message = Message(kind = MessageKind.LINK, authorId = author.id!!, content = content, linkId = linkId)
        messageWriteService.saveRootMessage(message, listOf(roomId))
        messageRepository.saveRootMessage(rootMessage(content), listOf(roomId))

        // Then
        assertThat(findIds("SELECT message_id FROM message_mentions")).containsExactly(message.id)
        // xmin은 행을 저장한 트랜잭션의 번호다.
        assertThat(findIds("SELECT m.id FROM messages m JOIN message_mentions mm ON mm.message_id = m.id AND mm.xmin = m.xmin"))
            .containsExactly(message.id)
    }

    @Test
    @DisplayName("언급을 저장하면 언급된 사용자의 id를 한 번씩 돌려주고, 검색용 글자에만 있는 아이디는 언급으로 보지 않는다")
    fun saveMentions_mentionedUsers_returnsSavedUserIds() {
        // Given
        val mentionedUserIds = listOf(author, minjun, hana).map { it.id!! }
        saveUser("seoyeon")
        val message = rootMessage("@author @minjun @nobody @MINJUN", continuedContents = listOf("@hana"), searchText = "@seoyeon")
        val messageWithoutMention = rootMessage("본문")
        listOf(message, messageWithoutMention).forEach { messageRepository.saveRootMessage(it, emptyList()) }

        // When
        val savedUserIds = messageMentionWriteService.saveMentions(message)
        val savedUserIdsWithoutMention = messageMentionWriteService.saveMentions(messageWithoutMention)

        // Then
        assertThat(savedUserIds).containsExactlyInAnyOrderElementsOf(mentionedUserIds)
        assertThat(savedUserIdsWithoutMention).isEmpty()
        assertThat(findIds("SELECT mentioned_user_id FROM message_mentions")).containsExactlyInAnyOrderElementsOf(mentionedUserIds)
    }

    @Test
    @DisplayName("20명을 부른 메시지를 올려도 1명을 부를 때와 SQL 수가 같다")
    fun createMessage_moreMentionedUsers_executesSameStatementCount() {
        // Given
        val handles = saveTwentyUsers().map { "@${it.handle}" }
        val requests = listOf(handles.take(1), handles).map { CreateMessageRequest(listOf(roomId), it.joinToString(" ")) }
        val authorId = author.id!!

        // When
        val messages = mutableListOf<MessageResponse>()
        val (oneUserStatementCount, twentyUsersStatementCount) =
            requests.map { sqlStatementCounter.countStatements { messages += messageWriteService.createMessage(authorId, it) } }

        // Then
        assertThat(messages.map { it.mentions.size }).containsExactly(1, 20)
        assertThat(twentyUsersStatementCount).isEqualTo(oneUserStatementCount)
    }

    @Test
    @DisplayName("언급이 있는 메시지 20개를 조립해도 1개일 때와 SQL 수가 같고, 메시지마다 자기 언급이 온다")
    fun assemble_moreMessagesWithMentions_executesSameStatementCount() {
        // Given
        val users = saveTwentyUsers()
        val messages = users.map { messageWriteService.saveRootMessage(rootMessage("@${it.handle} 보세요"), listOf(roomId)) }

        // When
        var responses = emptyList<MessageResponse>()
        val (oneMessageStatementCount, twentyMessagesStatementCount) =
            listOf(messages.take(1), messages).map {
                sqlStatementCounter.countStatements { responses = messageResponseAssembler.assemble(it, viewerId = null) }
            }

        // Then
        assertThat(responses.map { it.mentions }).isEqualTo(users.map { listOf(MessageMentionResponse(it.id!!, it.handle!!)) })
        assertThat(twentyMessagesStatementCount).isEqualTo(oneMessageStatementCount)
    }

    @Test
    @DisplayName("API 문서에서 메시지의 언급은 늘 오는 배열이고, 언급의 사용자 id와 아이디도 늘 온다")
    fun apiDocs_messageMentions_documentsRequiredValues() {
        // When
        val apiDocs = given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString()

        // Then
        val schemas = jacksonObjectMapper().readTree(apiDocs).path("components").path("schemas")
        val messageSchema = schemas.path("MessageResponse")
        assertThat(messageSchema.path("required").map { it.asText() }).contains("mentions")
        assertThat(messageSchema.path("properties").path("mentions").path("type").asText()).isEqualTo("array")
        assertThat(schemas.path("MessageMentionResponse").path("required").map { it.asText() }).contains("userId", "handle")
    }

    private fun createMessage(
        content: String,
        continuedContents: List<String> = emptyList(),
    ): Map<String, Any?> =
        write("/api/messages", mapOf("roomIds" to listOf(roomId), "content" to content, "continuedContents" to continuedContents), author)

    private fun createReply(
        parentMessageId: Any?,
        content: String,
        writer: User = author,
    ): Map<String, Any?> = write("/api/messages/$parentMessageId/replies", mapOf("content" to content), writer)

    private fun write(
        url: String,
        request: Map<String, Any>,
        writer: User,
    ): Map<String, Any?> =
        jwtTokenProvider.requestAs(writer).contentType(ContentType.JSON).body(request).post(url)
            .then().statusCode(HttpStatus.CREATED.value()).extract().path("data")

    private fun getMessage(messageId: Any?): Map<String, Any?> =
        given().get("/open-api/messages/$messageId").then().statusCode(HttpStatus.OK.value()).extract().path("data")

    private fun getReplies(
        messageId: Any?,
        viewer: User?,
    ): List<Map<String, Any?>> =
        jwtTokenProvider.requestAs(viewer).get("/open-api/messages/$messageId/replies")
            .then().statusCode(HttpStatus.OK.value()).extract().path("data.content")

    private fun Map<String, Any?>.mentions(): List<*>? = this["mentions"] as List<*>?

    private fun mentionOf(user: User): Map<String, String?> = mapOf("userId" to user.id.toString(), "handle" to user.handle)

    private fun saveUser(handle: String): User = userRepository.save(userRepository.saveTestUser().apply { this.handle = handle })

    private fun saveTwentyUsers(): List<User> = List(20) { saveUser("user.$it-a") }

    private fun rootMessage(
        content: String,
        continuedContents: List<String> = emptyList(),
        searchText: String = content,
    ): Message = Message(MessageKind.MESSAGE, author.id!!, content, continuedContents, searchText = searchText)

    private fun findIds(sql: String): List<UUID> = jdbcTemplate.queryForList(sql, UUID::class.java)
}
