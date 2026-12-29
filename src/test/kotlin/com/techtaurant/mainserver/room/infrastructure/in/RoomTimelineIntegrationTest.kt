package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageTimelineDirection
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMessage
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("방 대화 이어 읽기 통합 테스트")
class RoomTimelineIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val author by lazy { userRepository.saveTestUser() }
    private val room by lazy { tagRepository.saveTestRoom("Kotlin") }

    @Test
    @DisplayName("메시지 25개를 20개씩 읽으면 최근 20개가 오래된 것부터 오고, 이전 5개를 읽은 뒤 다음을 읽으면 처음 받은 20개가 다시 온다")
    fun getRoomMessages_readPreviousThenNext_returnsFirstPageAgain() {
        // Given
        saveMessages(1..25)

        // When
        val latestPage = getPage(size = 20)
        val previousPage = getPage(previousCursorOf(latestPage), size = 20)
        val nextPage = getPage(nextCursorOf(previousPage), size = 20)

        // Then
        assertPage(latestPage, contentsOf(6..25), hasPrevious = true, hasNext = false)
        assertPage(previousPage, contentsOf(1..5), hasPrevious = false, hasNext = true)
        assertPage(nextPage, contentsOf(6..25), hasPrevious = true, hasNext = false)
        assertPage(getPage(), contentsOf(6..25), hasPrevious = true, hasNext = false)
    }

    @Test
    @DisplayName("대화의 끝에서 받은 커서로 읽으면 빈 목록과 같은 커서가 오고, 새 메시지를 올린 뒤 다시 읽으면 그 메시지만 온다")
    fun getRoomMessages_nextCursorOfLastPage_returnsOnlyNewMessages() {
        // Given
        saveMessages(1..3)
        val lastCursor = nextCursorOf(getPage(size = 2))

        // When & Then
        val emptyPage = getPage(lastCursor)
        assertPage(emptyPage, emptyList(), hasPrevious = true, hasNext = false)
        assertThat(nextCursorOf(emptyPage)).isEqualTo(lastCursor)
        assertPage(getPage(previousCursorOf(emptyPage), size = 2), contentsOf(2..3), hasPrevious = true, hasNext = true)

        saveMessages(4..4)
        assertPage(getPage(lastCursor), contentsOf(4..4), hasPrevious = true, hasNext = false)
    }

    @Test
    @DisplayName("이전 메시지를 모두 지운 뒤 이전을 읽으면 빈 목록이 오고, 거기서 다음으로 이어 읽으면 남은 메시지가 한 번씩 온다")
    fun getRoomMessages_previousMessagesDeleted_continuesToRemainingMessages() {
        // Given
        val messageIds = saveMessages(1..25)
        val previousCursor = previousCursorOf(getPage(size = 20))
        messageIds.take(5).forEach { deleteMessage(it) }

        // When
        val emptyPage = getPage(previousCursor)
        val nextPage = getPage(nextCursorOf(emptyPage), size = 10)
        val lastPage = getPage(nextCursorOf(nextPage), size = 10)

        // Then
        assertPage(emptyPage, emptyList(), hasPrevious = false, hasNext = true)
        assertPage(nextPage, contentsOf(6..15), hasPrevious = true, hasNext = true)
        assertPage(lastPage, contentsOf(16..25), hasPrevious = true, hasNext = false)
    }

    @Test
    @DisplayName("같은 시각에 올라온 메시지 3개를 1개씩 이어 읽으면 어느 쪽으로 읽어도 셋 다 한 번씩 온다")
    fun getRoomMessages_sameCreatedAt_returnsEveryMessageOnce() {
        // Given
        listOf(2, 3, 1).forEach { number ->
            saveMessage("메시지 $number", minute = 0, messageId = UUID.fromString("00000000-0000-7000-8000-00000000000$number"))
        }

        // When
        val latestPage = getPage(size = 1)
        val secondPage = getPage(previousCursorOf(latestPage), size = 1)
        val oldestPage = getPage(previousCursorOf(secondPage), size = 1)
        val secondPageAgain = getPage(nextCursorOf(oldestPage), size = 1)
        val latestPageAgain = getPage(nextCursorOf(secondPageAgain), size = 1)

        // Then
        assertPage(latestPage, contentsOf(3..3), hasPrevious = true, hasNext = false)
        assertPage(secondPage, contentsOf(2..2), hasPrevious = true, hasNext = true)
        assertPage(oldestPage, contentsOf(1..1), hasPrevious = false, hasNext = true)
        assertPage(secondPageAgain, contentsOf(2..2), hasPrevious = true, hasNext = true)
        assertPage(latestPageAgain, contentsOf(3..3), hasPrevious = true, hasNext = false)
    }

    @Test
    @DisplayName("글과 줄 댓글만 고르면 그 둘만 오고, 답글만 고르면 빈 목록이 온다")
    fun getRoomMessages_kinds_returnsOnlyChosenKinds() {
        // Given
        val postId = savePost(author)
        val messageId = saveMessage("보통 메시지", minute = 0)
        saveMessage("대표 메시지", minute = 1, kind = MessageKind.POST, postId = postId)
        saveMessage("줄 댓글", minute = 2, kind = MessageKind.LINE, postId = postId)
        jdbcTemplate.insertTestMessage(author, parentMessageId = messageId)

        // When & Then
        val page = getPage(kinds = "POST,LINE")
        assertPage(page, listOf("대표 메시지", "줄 댓글"), hasPrevious = false, hasNext = false)
        assertThat(page.path<List<String>>("data.content.type")).containsExactly("MESSAGE", "MESSAGE")
        assertThat(page.path<List<String>>("data.content.createdAt")).containsExactly(createdAtOf(1).toString(), createdAtOf(2).toString())
        assertEmptyPageWithoutCursors(getPage(kinds = "REPLY"))
    }

    @Test
    @DisplayName("지운 메시지, 내가 차단한 사람의 메시지, 비공개 글의 메시지는 나오지 않으며, 로그인하지 않으면 차단은 듣지 않는다")
    fun getRoomMessages_hiddenMessages_returnsOnlyVisibleMessages() {
        // Given
        val (viewer, bannedUser) = List(2) { userRepository.saveTestUser() }
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        deleteMessage(saveMessage("지운 메시지", minute = 0))
        val messageId = saveMessage("보이는 메시지", minute = 1)
        jdbcTemplate.insertTestMessage(bannedUser, parentMessageId = messageId)
        saveMessage("차단한 사람의 메시지", minute = 2, author = bannedUser)
        saveMessage("내 비공개 글의 메시지", minute = 3, kind = MessageKind.POST, postId = savePost(viewer, PostStatusEnum.PRIVATE))

        // When
        val viewerPage = getPage(size = 1, user = viewer)
        val anonymousPage = getPage()

        // Then
        assertPage(viewerPage, listOf("보이는 메시지"), hasPrevious = false, hasNext = false)
        assertPage(anonymousPage, listOf("보이는 메시지", "차단한 사람의 메시지"), hasPrevious = false, hasNext = false)
        assertThat(viewerPage.path<List<Boolean>>("data.content[0].thread.replies.isBanned")).containsExactly(true)
        assertThat(anonymousPage.path<List<Boolean>>("data.content[0].thread.replies.isBanned")).containsExactly(false)
    }

    @Test
    @DisplayName("커서가 가리키던 글을 지워도 나머지 메시지가 한 번씩 이어진다")
    fun getRoomMessages_cursorPostDeleted_returnsRemainingMessagesOnce() {
        // Given
        saveMessages(1..2)
        val postId = savePost(author)
        saveMessage("대표 메시지", minute = 3, kind = MessageKind.POST, postId = postId)
        saveMessages(4..4)
        val previousCursor = previousCursorOf(getPage(size = 2))
        jdbcTemplate.update("DELETE FROM posts WHERE id = ?", postId)

        // When
        val previousPage = getPage(previousCursor)
        val nextPage = getPage(nextCursorOf(previousPage))

        // Then
        assertPage(previousPage, contentsOf(1..2), hasPrevious = false, hasNext = true)
        assertPage(nextPage, contentsOf(4..4), hasPrevious = true, hasNext = false)
    }

    @Test
    @DisplayName("다른 방에만 올라간 메시지는 나오지 않고, 두 방에 올라간 메시지는 두 방에 모두 나온다")
    fun getRoomMessages_messagesInOtherRoom_returnsOnlyMessagesOfRoom() {
        // Given
        val otherRoom = tagRepository.saveTestRoom("Spring")
        saveMessage("두 방의 메시지", minute = 0, rooms = listOf(room, otherRoom))
        saveMessage("다른 방의 메시지", minute = 1, rooms = listOf(otherRoom))

        // When & Then
        assertPage(getPage(), listOf("두 방의 메시지"), hasPrevious = false, hasNext = false)
        assertPage(getPage(room = otherRoom), listOf("두 방의 메시지", "다른 방의 메시지"), hasPrevious = false, hasNext = false)
    }

    @Test
    @DisplayName("대화가 없는 방은 두 커서가 모두 없는 빈 목록이고, 없는 방은 커서와 상관없이 404다")
    fun getRoomMessages_emptyOrUnknownRoom_returnsEmptyPageOrNotFound() {
        assertEmptyPageWithoutCursors(getPage())
        listOf(emptyMap(), mapOf("cursor" to "not-a-cursor")).forEach { queryParams ->
            assertError(UUID.randomUUID(), queryParams, RoomStatus.ROOM_NOT_FOUND)
        }
    }

    @Test
    @DisplayName("읽을 수 없는 커서와 DB가 담을 수 없는 시각의 커서에는 오류 없이 빈 목록이 온다")
    fun getRoomMessages_unreadableCursor_returnsEmptyPage() {
        // Given
        saveMessages(1..1)
        val outOfRangeCursors =
            listOf("+300000-01-01T00:00:00Z", "-10000-01-01T00:00:00Z").flatMap { createdAt ->
                MessageTimelineDirection.entries.map { MessageTimelineCursor(it, Instant.parse(createdAt), UUID.randomUUID()).encode() }
            }

        // When & Then
        assertPage(getPage(), contentsOf(1..1), hasPrevious = false, hasNext = false)
        (outOfRangeCursors + "not-a-cursor").forEach { assertEmptyPageWithoutCursors(getPage(it)) }
    }

    @Test
    @DisplayName("한 번에 읽을 수가 1~100을 벗어나거나 모르는 종류를 고르면 400이다")
    fun getRoomMessages_invalidRequest_returnsBadRequest() {
        saveMessages(1..1)
        assertPage(getPage(size = 100), contentsOf(1..1), hasPrevious = false, hasNext = false)
        listOf("size" to 0, "size" to 101, "kinds" to "POST,UNKNOWN").forEach { queryParam ->
            assertError(room.id!!, mapOf(queryParam), DefaultStatus.BAD_REQUEST)
        }
    }

    @Test
    @DisplayName("답글이 달린 대화가 1개인 방과 20개인 방을 읽는 SQL 수가 같다")
    fun getRoomMessages_moreMessages_keepsStatementCount() {
        // Given
        val reader = userRepository.saveTestUser()
        val roomByMessageCount = listOf(1, 20).associateWith { tagRepository.saveTestRoom("대화 ${it}개") }
        roomByMessageCount.forEach { (messageCount, room) ->
            repeat(messageCount) { minute ->
                val messageId = saveMessage("메시지", minute, author = userRepository.saveTestUser(), rooms = listOf(room))
                val replyId = jdbcTemplate.insertTestMessage(userRepository.saveTestUser(), parentMessageId = messageId)
                jdbcTemplate.insertTestMessage(author, parentMessageId = replyId, rootMessageId = messageId)
            }
        }

        // When
        val statementCounts =
            roomByMessageCount.map { (messageCount, room) ->
                sqlStatementCounter.countStatements { assertThat(contentsOf(getPage(room = room, user = reader))).hasSize(messageCount) }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    @Test
    @DisplayName("대화를 읽는 사이에 글의 제목을 바꾸고 비공개로 돌려도 읽기 시작한 때의 제목이 온다")
    fun getRoomMessages_postChangedWhileReading_returnsPostAsOfStart() {
        // Given
        val postId = savePost(author)
        saveMessage("대표 메시지", minute = 0, kind = MessageKind.POST, postId = postId)

        // When
        val request =
            TransactionTemplate(transactionManager).execute {
                // 대화를 고른 뒤에 읽는 테이블을 잠가, 고르기와 글 읽기 사이에 글이 바뀌게 한다.
                jdbcTemplate.execute("LOCK TABLE message_mentions IN ACCESS EXCLUSIVE MODE")
                jdbcTemplate.update("UPDATE posts SET title = '바꾼 제목', status = 'PRIVATE' WHERE id = ?", postId)
                CompletableFuture.supplyAsync { getPage() }.also { awaitWaitingForThisTransactionOrDone(it) }
            }!!

        // Then
        val page = request.get(10, TimeUnit.SECONDS)
        assertThat(page.path<List<String>>("data.content.thread.message.post.title")).containsExactly("글")
    }

    private fun saveMessages(numbers: IntRange): List<UUID> = numbers.map { saveMessage("메시지 $it", minute = it) }

    private fun saveMessage(
        content: String,
        minute: Int,
        author: User = this.author,
        rooms: List<Tag> = listOf(room),
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
        messageId: UUID? = null,
    ): UUID = messageRepository.saveTestRoomMessage(rooms, author, content, createdAtOf(minute), kind, postId, messageId)

    private fun createdAtOf(minute: Int): Instant = Instant.parse("2026-12-01T10:00:00.123456Z").plusSeconds(minute * 60L)

    private fun savePost(
        author: User,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = author, status = status)).id!!

    private fun deleteMessage(messageId: UUID) {
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", messageId)
    }

    private fun getPage(
        cursor: String? = null,
        size: Int? = null,
        kinds: String? = null,
        user: User? = null,
        room: Tag = this.room,
    ): ExtractableResponse<Response> {
        val queryParams = listOfNotNull(cursor?.let { "cursor" to it }, size?.let { "size" to it }, kinds?.let { "kinds" to it }).toMap()
        return get(room.id!!, queryParams, user).statusCode(HttpStatus.OK.value()).extract()
    }

    private fun get(
        roomId: UUID,
        queryParams: Map<String, Any>,
        user: User? = null,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(user).queryParams(queryParams).get("/open-api/rooms/{roomId}/messages", roomId).then()

    private fun contentsOf(numbers: IntRange): List<String> = numbers.map { "메시지 $it" }

    private fun contentsOf(page: ExtractableResponse<Response>): List<String> = page.path("data.content.thread.message.content")

    private fun previousCursorOf(page: ExtractableResponse<Response>): String? = page.path("data.previousCursor")

    private fun nextCursorOf(page: ExtractableResponse<Response>): String? = page.path("data.nextCursor")

    private fun assertPage(
        page: ExtractableResponse<Response>,
        contents: List<String>,
        hasPrevious: Boolean,
        hasNext: Boolean,
    ) {
        assertThat(contentsOf(page)).isEqualTo(contents)
        assertThat(page.path<Map<String, Any?>>("data"))
            .containsEntry("hasPrevious", hasPrevious)
            .containsEntry("hasNext", hasNext)
            .containsEntry("size", contents.size)
        assertThat(previousCursorOf(page) != null).isEqualTo(hasPrevious)
        assertThat(nextCursorOf(page)).isNotNull()
    }

    private fun assertEmptyPageWithoutCursors(page: ExtractableResponse<Response>) {
        val emptyPage =
            mapOf(
                "content" to emptyList<Any>(),
                "previousCursor" to null,
                "hasPrevious" to false,
                "nextCursor" to null,
                "hasNext" to false,
                "size" to 0,
            )
        assertThat(page.path<Map<String, Any?>>("data")).isEqualTo(emptyPage)
    }

    private fun assertError(
        roomId: UUID,
        queryParams: Map<String, Any>,
        status: StatusIfs,
    ) {
        get(roomId, queryParams).statusCode(status.getHttpStatusCode()).body("status", equalTo(status.getCustomStatusCode()))
    }

    // 고르기와 글 읽기를 다른 순서로 하는 구현은 기다리지 않고 끝날 수 있으므로 끝난 것도 확인한다.
    private fun awaitWaitingForThisTransactionOrDone(request: CompletableFuture<*>) {
        await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until {
            request.isDone ||
                jdbcTemplate.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid)))",
                    Boolean::class.java,
                ) == true
        }
    }
}
