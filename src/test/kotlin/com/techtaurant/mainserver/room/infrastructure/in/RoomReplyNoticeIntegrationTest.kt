package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMessage
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@DisplayName("다른 방에서 달린 답글의 알림 행 통합 테스트")
class RoomReplyNoticeIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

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

    private val author by lazy { userRepository.saveTestUser() }
    private val replier by lazy { userRepository.saveTestUser() }
    private val repliedRoom by lazy { tagRepository.saveTestRoom("Kotlin") }
    private val noticedRoom by lazy { tagRepository.saveTestRoom("Spring") }

    @Test
    @DisplayName("여러 방에 있는 메시지에 한 방에서 답글을 달면, 답글의 답글까지 그 방을 뺀 나머지 방의 대화에만 알림 행이 생긴다")
    fun createMessageReply_fromOneOfMessageRooms_leavesNoticeOnlyInOtherRooms() {
        // Given
        val otherRoom = tagRepository.saveTestRoom("Database")
        val messageId = saveMessage("두 방 너머의 메시지", rooms = listOf(repliedRoom, noticedRoom, otherRoom))

        // When
        val reply = replyFrom(messageId, repliedRoom)
        val nestedReply = replyFrom(reply.id, repliedRoom, user = author)

        // Then
        val expectedLines = listOf(messageLine(messageId), noticeLine(reply.id), noticeLine(nestedReply.id))
        assertThat(linesOf(getPage(repliedRoom))).containsExactly(messageLine(messageId))
        assertThat(linesOf(getPage(noticedRoom))).isEqualTo(expectedLines)
        assertThat(linesOf(getPage(otherRoom))).isEqualTo(expectedLines)
        // 답글을 단 사람에게도 다른 방의 알림 행은 보인다.
        val entries = getPage(noticedRoom, user = replier).path<List<Map<String, Any?>>>("data.content")
        assertThat(entries).hasSize(3)
        assertThat(entries[0]).containsEntry("type", "MESSAGE").containsEntry("replyNotice", null)
        assertThat(entries[1]).isEqualTo(noticeEntry(reply, messageId, replier, "두 방 너머의 메시지"))
        assertThat(entries[2]).isEqualTo(noticeEntry(nestedReply, messageId, author, "두 방 너머의 메시지"))
    }

    @Test
    @DisplayName("방을 보내지 않거나, 방이 하나뿐인 메시지이거나, 그 메시지가 없는 방을 보내면 답글은 저장되고 알림 행은 없다")
    fun createMessageReply_noticeNotPossible_savesReplyWithoutNotice() {
        // Given
        val otherRoom = tagRepository.saveTestRoom("Database")
        val sharedMessageId = saveMessage("두 방의 메시지")
        val singleRoomMessageId = saveMessage("한 방의 메시지", rooms = listOf(repliedRoom))

        // When
        listOf(
            sharedMessageId to null,
            singleRoomMessageId to repliedRoom.id,
            sharedMessageId to otherRoom.id,
            sharedMessageId to UUID.randomUUID(),
        ).forEach { (messageId, roomId) -> createReply(messageId, roomId).statusCode(HttpStatus.CREATED.value()) }

        // Then
        assertThat(linesOf(getPage(repliedRoom))).containsExactly(messageLine(sharedMessageId), messageLine(singleRoomMessageId))
        assertThat(linesOf(getPage(noticedRoom))).containsExactly(messageLine(sharedMessageId))
        assertThat(linesOf(getPage(otherRoom))).isEmpty()
    }

    @Test
    @DisplayName("알림 행이 생긴 뒤 답글을 지우거나, 맨 위 메시지를 지우거나, 그 글을 비공개로 돌리면 알림 행이 사라진다")
    fun getRoomMessages_replyOrRootMessageHidden_removesNotice() {
        // Given
        val postId = savePost()
        val keptMessageId = saveMessage("답글을 지울 메시지")
        val deletedMessageId = saveMessage("지울 메시지")
        val lineMessageId = saveMessage("비공개가 될 글의 줄 댓글", kind = MessageKind.LINE, postId = postId)
        val replies = listOf(keptMessageId, deletedMessageId, lineMessageId).map { replyFrom(it, repliedRoom) }
        assertThat(linesOf(getPage(noticedRoom))).containsSubsequence(replies.map { noticeLine(it.id) })

        // When
        deleteMessage(replies[0].id)
        deleteMessage(deletedMessageId)
        jdbcTemplate.update("UPDATE posts SET status = 'PRIVATE' WHERE id = ?", postId)

        // Then
        assertThat(linesOf(getPage(noticedRoom))).containsExactly(messageLine(keptMessageId))
        assertThat(linesOf(getPage(noticedRoom, aroundMessageId = keptMessageId))).containsExactly(messageLine(keptMessageId))
    }

    @Test
    @DisplayName("내가 차단한 사람이 단 답글과 차단한 사람의 메시지에 달린 답글의 알림 행은 나에게만 없고 다른 사람에게는 있다")
    fun getRoomMessages_replierOrRootAuthorBanned_hidesNoticeOnlyFromViewer() {
        // Given
        val (viewer, bannedUser) = List(2) { userRepository.saveTestUser() }
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val messageId = saveMessage("보이는 메시지")
        val bannedUserMessageId = saveMessage("차단한 사람의 메시지", author = bannedUser)

        // When
        val bannedReply = replyFrom(messageId, repliedRoom, user = bannedUser)
        val replyToBannedUser = replyFrom(bannedUserMessageId, repliedRoom)

        // Then
        val allLines =
            listOf(
                messageLine(messageId),
                messageLine(bannedUserMessageId),
                noticeLine(bannedReply.id),
                noticeLine(replyToBannedUser.id),
            )
        assertThat(linesOf(getPage(noticedRoom, user = userRepository.saveTestUser()))).isEqualTo(allLines)
        assertThat(linesOf(getPage(noticedRoom))).isEqualTo(allLines)
        assertThat(linesOf(getPage(noticedRoom, user = viewer))).containsExactly(messageLine(messageId))
    }

    @Test
    @DisplayName("알림 행 뒤에 메시지를 올리면 알림 행이 그 메시지보다 위에 온다")
    fun getRoomMessages_messageAfterNotice_ordersNoticeAboveMessage() {
        // Given
        val messageId = saveMessage("답글이 달릴 메시지")
        val reply = replyFrom(messageId, repliedRoom)

        // When
        val laterMessageId = saveMessage("나중 메시지", rooms = listOf(noticedRoom))

        // Then
        assertThat(linesOf(getPage(noticedRoom)))
            .containsExactly(messageLine(messageId), noticeLine(reply.id), messageLine(laterMessageId))
    }

    @Test
    @DisplayName("메시지와 알림 행의 시각이 같으면 메시지 ID와 답글 ID의 순서로 서고, 1개씩 이어 읽어도 한 번씩 온다")
    fun getRoomMessages_noticeAndMessagesAtSameTime_ordersById() {
        // Given
        val messageId = saveMessage("답글이 달릴 메시지")
        val reply = replyFrom(messageId, repliedRoom)
        val replyCreatedAt = Instant.parse(reply.createdAt)
        val (smallerId, largerId) =
            listOf("00000000-0000-7000-8000-000000000001", "7fffffff-ffff-7fff-bfff-ffffffffffff").map { id ->
                saveMessage("같은 시각의 메시지", rooms = listOf(noticedRoom), createdAt = replyCreatedAt, messageId = UUID.fromString(id))
            }

        // When
        val backwardPages = readBackward(getPage(noticedRoom, size = 1), size = 1)
        val forwardPages = readForward(backwardPages.last(), size = 1)

        // Then
        val expectedLines = listOf(messageLine(messageId), messageLine(smallerId), noticeLine(reply.id), messageLine(largerId))
        assertThat(backwardPages.reversed().flatMap { linesOf(it) }).isEqualTo(expectedLines)
        assertThat(forwardPages.flatMap { linesOf(it) }).isEqualTo(expectedLines)
    }

    @Test
    @DisplayName("메시지와 알림 행이 번갈아 있는 대화를 3개씩 앞뒤 양쪽 끝까지 읽으면 모든 줄이 한 번씩 온다")
    fun getRoomMessages_alternatingMessagesAndNotices_returnsEveryLineOnce() {
        // Given
        val expectedLines = saveAlternatingLines(pairCount = 4).lines

        // When
        val backwardPages = readBackward(getPage(noticedRoom, size = 3), size = 3)
        val forwardPages = readForward(backwardPages.last(), size = 3)

        // Then
        assertThat(backwardPages.map { linesOf(it).size }).containsExactly(3, 3, 2)
        assertThat(backwardPages.reversed().flatMap { linesOf(it) }).isEqualTo(expectedLines)
        assertThat(forwardPages.map { linesOf(it).size }).containsExactly(2, 3, 3)
        assertThat(forwardPages.flatMap { linesOf(it) }).isEqualTo(expectedLines)
    }

    @Test
    @DisplayName("알림 행 사이의 메시지를 열면 앞뒤에 알림 행이 섞여 오고, 두 커서로 양쪽 끝까지 읽으면 모든 줄이 한 번씩 온다")
    fun getRoomMessages_aroundMessageBetweenNotices_returnsNeighboringNotices() {
        // Given
        val (messageIds, expectedLines) = saveAlternatingLines(pairCount = 4)

        // When
        val page = getPage(noticedRoom, size = 5, aroundMessageId = messageIds[2])
        val backwardPages = readBackward(page, size = 3)
        val forwardPages = readForward(page, size = 3)

        // Then
        assertThat(linesOf(page)).isEqualTo(expectedLines.subList(2, 7))
        assertThat(page.path<Boolean>("data.hasPrevious")).isTrue()
        assertThat(page.path<Boolean>("data.hasNext")).isTrue()
        assertThat((backwardPages.reversed() + forwardPages.drop(1)).flatMap { linesOf(it) }).isEqualTo(expectedLines)
    }

    @Test
    @DisplayName("메시지 뒤에 알림 행만 한 번에 읽을 수보다 많이 이어져도 다음 대화가 있다고 알리고 모두 이어진다")
    fun getRoomMessages_moreNoticesThanPageSize_keepsEveryNotice() {
        // Given
        val messageId = saveMessage("답글이 4개 달릴 메시지")
        val noticeLines = List(4) { noticeLine(replyFrom(messageId, repliedRoom).id) }

        // When
        val messageOnlyPage = getPage(noticedRoom, size = 2, aroundMessageId = messageId)
        val forwardPages = readForward(messageOnlyPage, size = 3)

        // Then
        assertThat(linesOf(messageOnlyPage)).containsExactly(messageLine(messageId))
        assertThat(messageOnlyPage.path<Boolean>("data.hasNext")).isTrue()
        assertThat(forwardPages.drop(1).map { linesOf(it) }).containsExactly(noticeLines.take(3), noticeLines.drop(3))
    }

    @Test
    @DisplayName("종류를 고르면 알림 행은 나오지 않고 더 읽을 대화에도 세지 않는다")
    fun getRoomMessages_kinds_excludesNotices() {
        // Given
        val messageId = saveMessage("답글이 달릴 메시지")
        createReply(messageId, repliedRoom.id).statusCode(HttpStatus.CREATED.value())

        // When
        val pages =
            listOf(
                getPage(noticedRoom, size = 1, kinds = "MESSAGE"),
                getPage(noticedRoom, size = 1, kinds = "MESSAGE,POST,LINE,LINK,REPLY"),
                getPage(noticedRoom, size = 1, kinds = "MESSAGE", aroundMessageId = messageId),
            )
        val emptyPages = listOf(getPage(noticedRoom, kinds = "REPLY"), getPage(noticedRoom, kinds = "LINK", aroundMessageId = messageId))

        // Then
        pages.forEach { page ->
            assertThat(linesOf(page)).containsExactly(messageLine(messageId))
            assertThat(page.path<Boolean>("data.hasPrevious")).isFalse()
            assertThat(page.path<Boolean>("data.hasNext")).isFalse()
        }
        emptyPages.forEach { assertThat(linesOf(it)).isEmpty() }
    }

    @Test
    @DisplayName("알림 행의 메시지 앞부분은 40자까지이고 더 길면 …가 붙으며, 이모지는 한 자로 세고 본문이 없으면 빈 문자열이다")
    fun getRoomMessages_noticeRootContent_returnsPreview() {
        // Given
        val digits = "1234567890"
        val linkId = linkRepository.save(Link(title = "링크", url = "https://example.com", summary = "요약")).id
        val messageIds =
            listOf(digits.repeat(5), digits.repeat(4), "😀".repeat(40), "😀".repeat(40) + "끝").map { saveMessage(it) } +
                saveMessage("", kind = MessageKind.LINK, linkId = linkId)

        // When
        messageIds.forEach { replyFrom(it, repliedRoom) }

        // Then
        val previews =
            getPage(noticedRoom).path<List<Map<String, Any?>>>("data.content")
                .mapNotNull { (it["replyNotice"] as Map<*, *>?)?.get("rootContentPreview") }
        assertThat(previews).containsExactly(digits.repeat(4) + "…", digits.repeat(4), "😀".repeat(40), "😀".repeat(40) + "…", "")
    }

    @Test
    @DisplayName("알림 행이 1개인 방과 20개인 방을 읽는 SQL 수가 같다")
    fun getRoomMessages_moreNotices_keepsStatementCount() {
        // Given
        val reader = userRepository.saveTestUser()
        val roomByNoticeCount = listOf(1, 20).associateWith { tagRepository.saveTestRoom("알림 ${it}개") }
        roomByNoticeCount.forEach { (noticeCount, room) ->
            repeat(noticeCount) {
                val messageId = saveMessage("메시지", author = userRepository.saveTestUser(), rooms = listOf(repliedRoom, room))
                replyFrom(messageId, repliedRoom, user = userRepository.saveTestUser())
            }
        }

        // When
        val statementCounts =
            roomByNoticeCount.map { (noticeCount, room) ->
                sqlStatementCounter.countStatements {
                    val lines = linesOf(getPage(room, user = reader, size = 100))
                    assertThat(lines.filter { it.startsWith("REPLY_NOTICE") }).hasSize(noticeCount)
                }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    @Test
    @DisplayName("답글을 지우면 그 아래의 답글은 바로 아래가 아니어도 알림 행이 없다")
    fun getRoomMessages_replyBelowDeletedReply_removesNotice() {
        // Given
        val messageId = saveMessage("답글이 이어질 메시지")
        val firstReply = replyFrom(messageId, repliedRoom)
        val secondReply = replyFrom(firstReply.id, repliedRoom)
        val thirdReply = replyFrom(secondReply.id, repliedRoom)
        replyFrom(thirdReply.id, repliedRoom)
        assertThat(linesOf(getPage(noticedRoom))).hasSize(5)

        // When
        deleteMessage(secondReply.id)

        // Then
        assertThat(linesOf(getPage(noticedRoom))).containsExactly(messageLine(messageId), noticeLine(firstReply.id))
    }

    @Test
    @DisplayName("차단한 사람을 언급한 메시지의 앞부분은 차단한 사람에게만 본문처럼 가려지고, 가린 본문에서 40자를 자른다")
    fun getRoomMessages_noticeRootMentionsBannedUser_masksPreviewLikeContent() {
        // Given
        val bannedUser = userRepository.saveTestUser(handle = "banned")
        val viewer = userRepository.saveTestUser()
        // 언급이 40번째 글자에 걸치므로, 자른 뒤에 가리면 아이디 조각이 남는다.
        val content = "가".repeat(35) + " @banned " + "나".repeat(10)
        replyFrom(createMessageWithMention(content), repliedRoom)
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))

        // When
        val viewerPage = getPage(noticedRoom, user = viewer)
        val otherPages = listOf(getPage(noticedRoom, user = userRepository.saveTestUser()), getPage(noticedRoom))

        // Then
        val maskedContent = firstContentOf(viewerPage)
        assertThat(maskedContent).doesNotContain("@banned")
        assertThat(previewsOf(viewerPage)).containsExactly(maskedContent.take(40) + "…")
        otherPages.forEach { page ->
            assertThat(firstContentOf(page)).isEqualTo(content)
            assertThat(previewsOf(page)).containsExactly(content.take(40) + "…")
        }
    }

    @Test
    @DisplayName("시각이 같고 ID의 첫 비트가 1인 메시지는 DB의 순서대로 알림 행 뒤에 서고, 1개씩 이어 읽어도 한 번씩 온다")
    fun getRoomMessages_sameCreatedAtWithHighBitId_ordersAsDatabase() {
        // Given
        val messageId = saveMessage("답글이 달릴 메시지")
        val reply = replyFrom(messageId, repliedRoom)
        val highBitId =
            saveMessage(
                "같은 시각의 메시지",
                rooms = listOf(noticedRoom),
                createdAt = Instant.parse(reply.createdAt),
                messageId = UUID.fromString("ffffffff-ffff-7fff-bfff-ffffffffffff"),
            )

        // When
        val latestPage = getPage(noticedRoom, size = 2)
        val backwardPages = readBackward(getPage(noticedRoom, size = 1), size = 1)
        val forwardPages = readForward(backwardPages.last(), size = 1)

        // Then
        val expectedLines = listOf(messageLine(messageId), noticeLine(reply.id), messageLine(highBitId))
        assertThat(linesOf(latestPage)).isEqualTo(expectedLines.takeLast(2))
        assertThat(backwardPages.reversed().flatMap { linesOf(it) }).isEqualTo(expectedLines)
        assertThat(forwardPages.flatMap { linesOf(it) }).isEqualTo(expectedLines)
    }

    private fun saveMessage(
        content: String,
        author: User = this.author,
        rooms: List<Tag> = listOf(repliedRoom, noticedRoom),
        createdAt: Instant = Instant.now().truncatedTo(ChronoUnit.MICROS),
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
        messageId: UUID? = null,
        linkId: UUID? = null,
    ): UUID = messageRepository.saveTestRoomMessage(rooms, author, content, createdAt, kind, postId, messageId, linkId)

    // 알림 받는 방의 대화가 메시지, 그 메시지의 알림 행 순서로 번갈아 선다.
    private fun saveAlternatingLines(pairCount: Int): AlternatingLines {
        val pairs =
            (1..pairCount).map { number ->
                val messageId = saveMessage("메시지 $number")
                messageId to replyFrom(messageId, repliedRoom).id
            }
        return AlternatingLines(
            messageIds = pairs.map { (messageId, _) -> messageId },
            lines = pairs.flatMap { (messageId, replyId) -> listOf(messageLine(messageId), noticeLine(replyId)) },
        )
    }

    private fun savePost(): UUID =
        postRepository.save(Post(title = "글", content = "본문", author = author, status = PostStatusEnum.PUBLISHED)).id!!

    private fun createReply(
        parentMessageId: UUID,
        roomId: Any?,
        user: User = replier,
    ): ValidatableResponse {
        val requestBody = listOfNotNull("content" to "답글", roomId?.let { "roomId" to it.toString() }).toMap()
        return jwtTokenProvider.requestAs(user).contentType(ContentType.JSON).body(requestBody)
            .post("/api/messages/{messageId}/replies", parentMessageId).then()
    }

    private fun replyFrom(
        parentMessageId: UUID,
        room: Tag,
        user: User = replier,
    ): SavedReply {
        val response = createReply(parentMessageId, room.id, user).statusCode(HttpStatus.CREATED.value()).extract()
        return SavedReply(UUID.fromString(response.path("data.id")), response.path("data.createdAt"))
    }

    private fun deleteMessage(messageId: UUID) {
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", messageId)
    }

    private fun getPage(
        room: Tag,
        cursor: String? = null,
        size: Int? = null,
        kinds: String? = null,
        user: User? = null,
        aroundMessageId: UUID? = null,
    ): ExtractableResponse<Response> {
        val queryParams =
            listOf("cursor" to cursor, "size" to size, "kinds" to kinds, "aroundMessageId" to aroundMessageId)
                .mapNotNull { (name, value) -> value?.let { name to it } }
                .toMap()
        return jwtTokenProvider.requestAs(user).queryParams(queryParams).get("/open-api/rooms/{roomId}/messages", room.id)
            .then().statusCode(HttpStatus.OK.value()).extract()
    }

    // 같은 쪽이 되풀이돼도 끝나도록 읽는 횟수를 막는다.
    private fun readBackward(
        page: ExtractableResponse<Response>,
        size: Int,
    ): List<ExtractableResponse<Response>> =
        generateSequence(page) { newer ->
            newer.path<String?>("data.previousCursor")?.let { getPage(noticedRoom, cursor = it, size = size) }
        }.take(10).toList()

    private fun readForward(
        page: ExtractableResponse<Response>,
        size: Int,
    ): List<ExtractableResponse<Response>> =
        generateSequence(page) { older ->
            older.path<String?>("data.nextCursor")
                ?.takeIf { older.path("data.hasNext") }
                ?.let { getPage(noticedRoom, cursor = it, size = size) }
        }.take(10).toList()

    private fun createMessageWithMention(content: String): UUID {
        val requestBody = mapOf("content" to content, "roomIds" to listOf(repliedRoom.id, noticedRoom.id))
        val response =
            jwtTokenProvider.requestAs(author).contentType(ContentType.JSON).body(requestBody).post("/api/messages")
                .then().statusCode(HttpStatus.CREATED.value()).extract()
        return UUID.fromString(response.path("data.id"))
    }

    private fun firstContentOf(page: ExtractableResponse<Response>): String = page.path("data.content[0].thread.message.content")

    private fun previewsOf(page: ExtractableResponse<Response>): List<Any?> =
        page.path<List<Map<String, Any?>>>("data.content").mapNotNull { (it["replyNotice"] as Map<*, *>?)?.get("rootContentPreview") }

    private fun linesOf(page: ExtractableResponse<Response>): List<String> =
        page.path<List<Map<String, Any?>>>("data.content").map { entry ->
            val thread = entry["thread"] as Map<*, *>?
            val replyNotice = entry["replyNotice"] as Map<*, *>?
            val lineId = (thread?.get("message") as Map<*, *>?)?.get("id") ?: replyNotice?.get("replyMessageId")
            "${entry["type"]} $lineId"
        }

    private fun messageLine(messageId: UUID): String = "MESSAGE $messageId"

    private fun noticeLine(replyMessageId: UUID): String = "REPLY_NOTICE $replyMessageId"

    private fun noticeEntry(
        reply: SavedReply,
        rootMessageId: UUID,
        replyAuthor: User,
        rootContentPreview: String,
    ): Map<String, Any?> =
        mapOf(
            "type" to "REPLY_NOTICE",
            "createdAt" to reply.createdAt,
            "thread" to null,
            "replyNotice" to
                mapOf(
                    "replyMessageId" to reply.id.toString(),
                    "rootMessageId" to rootMessageId.toString(),
                    "replierName" to replyAuthor.name,
                    "rootContentPreview" to rootContentPreview,
                ),
        )

    private data class SavedReply(val id: UUID, val createdAt: String)

    private data class AlternatingLines(val messageIds: List<UUID>, val lines: List<String>)
}
