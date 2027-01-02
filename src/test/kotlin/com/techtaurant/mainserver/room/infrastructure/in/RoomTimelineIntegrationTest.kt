package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.dto.MessageTimelineCursor
import com.techtaurant.mainserver.message.entity.Message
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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.ZoneOffset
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
    @DisplayName("한 번에 읽을 수가 1~100을 벗어나거나, 모르는 종류를 고르거나, 열 메시지의 id가 UUID가 아니면 400이다")
    fun getRoomMessages_invalidRequest_returnsBadRequest() {
        saveMessages(1..1)
        assertPage(getPage(size = 100), contentsOf(1..1), hasPrevious = false, hasNext = false)
        listOf("size" to 0, "size" to 101, "kinds" to "POST,UNKNOWN", "aroundMessageId" to "not-a-uuid").forEach { queryParam ->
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

    @ParameterizedTest(name = "{0}번째 메시지를 {1}개로 열면 {2}~{3}번째가 온다")
    @CsvSource(
        "10, 20, 1, 19",
        "11, 20, 1, 20",
        "12, 20, 2, 21",
        "40, 20, 30, 49",
        "41, 20, 31, 50",
        "50, 20, 40, 50",
        "25, 1, 25, 25",
        "25, 2, 24, 25",
        "25, 5, 23, 27",
        "25, 100, 1, 50",
    )
    @DisplayName("메시지 50개 가운데 하나를 열면 그 메시지를 가운데 둔 앞뒤가 오고, 한쪽이 모자라도 다른 쪽을 더 채우지 않는다")
    fun getRoomMessages_aroundMessage_returnsPageAroundIt(
        number: Int,
        size: Int,
        firstNumber: Int,
        lastNumber: Int,
    ) {
        // Given
        val messageId = saveMessages(1..50)[number - 1]

        // When
        val page = getPage(size = size, aroundMessageId = messageId)

        // Then
        val focusedMessage = focusedMessageOf(messageId, "메시지 $number")
        assertPage(page, contentsOf(firstNumber..lastNumber), hasPrevious = firstNumber > 1, hasNext = lastNumber < 50, focusedMessage)
    }

    @Test
    @DisplayName("메시지 50개 가운데 25번째를 연 뒤 두 커서로 양쪽 끝까지 읽으면 50개가 한 번씩 온다")
    fun getRoomMessages_aroundMessageThenBothCursors_returnsEveryMessageOnce() {
        // Given
        val messageId = saveMessages(1..50)[24]

        // When
        val page = getPage(aroundMessageId = messageId)

        // Then
        assertPage(page, contentsOf(15..34), hasPrevious = true, hasNext = true, focusedMessageOf(messageId, "메시지 25"))
        assertThat(readToBothEnds(page, size = 20, messageId)).isEqualTo(contentsOf(1..50))
    }

    @Test
    @DisplayName("쓴 순서와 다르게 올라왔거나 같은 시각에 올라온 메시지도 이 방에 올라온 순서의 앞뒤로 열리고, 양쪽 끝까지 한 번씩 이어진다")
    fun getRoomMessages_aroundMessageWithOtherRoomOrder_followsOrderOfRoom() {
        // Given
        val rooms = listOf(tagRepository.saveTestRoom("Spring"), room)
        val messageIds =
            (1..5).map { number ->
                val messageId = UUID.fromString("00000000-0000-7000-8000-00000000000$number")
                saveMessage("메시지 $number", minute = 10 - number, rooms = rooms, messageId = messageId)
            }
        val updateRoomCreatedAt = "UPDATE message_rooms SET created_at_utc = ? WHERE message_id = ? AND tag_id = ?"
        messageIds.forEachIndexed { index, messageId ->
            jdbcTemplate.update(updateRoomCreatedAt, createdAtOf((index + 1) / 2).atOffset(ZoneOffset.UTC), messageId, room.id)
        }

        // When & Then
        (1..5).forEach { number ->
            val messageId = messageIds[number - 1]
            val page = getPage(size = 3, aroundMessageId = messageId)
            val numbers = (number - 1).coerceAtLeast(1)..(number + 1).coerceAtMost(5)
            val focusedMessage = focusedMessageOf(messageId, "메시지 $number")
            assertPage(page, contentsOf(numbers), hasPrevious = number > 2, hasNext = number < 4, focusedMessage)
            assertThat(readToBothEnds(page, size = 3, messageId)).isEqualTo(contentsOf(1..5))
        }
    }

    @ParameterizedTest(name = "답글 {0}개 가운데 {1}번째를 열면 묶음에 답글 {2}개가 온다")
    @CsvSource("3, 3, 3", "120, 110, 100")
    @DisplayName("답글을 열면 그 답글이 달린 맨 위 메시지의 앞뒤가 오고, 묶음에는 그 답글까지 최대 100개가 담긴다")
    fun getRoomMessages_aroundReply_returnsPageAroundRootMessage(
        replyCount: Int,
        number: Int,
        shownReplyCount: Int,
    ) {
        // Given
        val messageId = saveMessages(1..9)[4]
        val replyId = (1..replyCount).map { saveReply(messageId, "답글 $it", minute = it) }[number - 1]

        // When
        val page = getPage(size = 4, aroundMessageId = replyId)

        // Then
        assertPage(page, contentsOf(3..6), hasPrevious = true, hasNext = true, focusedMessageOf(replyId, "답글 $number", messageId))
        assertThat(page.path<List<String>>("data.content[2].thread.replies.content")).isEqualTo((1..shownReplyCount).map { "답글 $it" })
    }

    @Test
    @DisplayName("거르기에 맞지 않는 메시지를 열면 가려졌다는 표시와 함께 거른 최근 대화가 오고, 답글은 맨 위 메시지의 종류를 따라 걸러진다")
    fun getRoomMessages_aroundMessageWithKinds_tellsWhetherItIsHidden() {
        // Given
        val postId = savePost(author)
        val linkId = linkRepository.save(Link(title = "링크", url = "https://example.com", summary = "요약")).id
        val messageId = saveMessage("보통 메시지", minute = 0)
        val lineIds = (1..5).map { saveMessage("줄 댓글 $it", minute = it * 2, kind = MessageKind.LINE, postId = postId) }
        val linkContents = listOf("링크 1", "링크 2", "링크 3", "")
        val linkIds = (1..4).map { saveMessage(linkContents[it - 1], minute = it * 2 + 1, kind = MessageKind.LINK, linkId = linkId) }
        val replyId = saveReply(messageId, "보통 메시지의 답글")
        val lineReplyId = saveReply(lineIds[2], "줄 댓글의 답글")

        // When & Then
        listOf(
            messageId to focusedMessageOf(messageId, "보통 메시지", isHiddenByFilter = true),
            replyId to focusedMessageOf(replyId, "보통 메시지의 답글", messageId, isHiddenByFilter = true),
        ).forEach { (hiddenMessageId, focusedMessage) ->
            val latestPage = getPage(size = 3, kinds = "LINK", aroundMessageId = hiddenMessageId)
            assertPage(latestPage, linkContents.takeLast(3), hasPrevious = true, hasNext = false, focusedMessage)
        }

        val linePage = getPage(size = 3, kinds = "LINE", aroundMessageId = lineReplyId)
        val focusedReply = focusedMessageOf(lineReplyId, "줄 댓글의 답글", lineIds[2])
        assertPage(linePage, listOf("줄 댓글 2", "줄 댓글 3", "줄 댓글 4"), hasPrevious = true, hasNext = true, focusedReply)
        assertEmptyPageWithoutCursors(getPage(kinds = "REPLY", aroundMessageId = lineReplyId), focusedReply + ("isHiddenByFilter" to true))

        val linkPage = getPage(size = 3, kinds = "LINK", aroundMessageId = linkIds.last())
        assertPage(linkPage, linkContents.takeLast(2), hasPrevious = true, hasNext = false, focusedMessageOf(linkIds.last(), content = ""))
    }

    @Test
    @DisplayName("없거나, 지웠거나, 다른 방의 것이거나, 볼 수 없는 메시지와 그 답글을 열면 거르기와 상관없이 찾은 메시지 없이 최근 대화가 온다")
    fun getRoomMessages_aroundInvisibleMessage_returnsLatestPageWithoutFocusedMessage() {
        // Given
        val (viewer, bannedUser) = List(2) { userRepository.saveTestUser() }
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val postId = savePost(author)
        val messageIds = (1..3).map { saveMessage("메시지 $it", minute = it, kind = MessageKind.LINE, postId = postId) }
        val privatePostId = savePost(viewer, PostStatusEnum.PRIVATE)
        val hiddenRootIds =
            listOf(
                saveMessage("지운 메시지", minute = 0).also { deleteMessage(it) },
                saveMessage("다른 방의 메시지", minute = 0, rooms = listOf(tagRepository.saveTestRoom("Spring"))),
                saveMessage("차단한 사람의 메시지", minute = 0, author = bannedUser),
                saveMessage("내 비공개 글의 메시지", minute = 0, kind = MessageKind.POST, postId = privatePostId),
            )
        val hiddenReplyIds = hiddenRootIds.map { saveReply(it, "볼 수 없는 메시지의 답글") }
        val deletedReplyId = saveReply(messageIds[0], "지운 답글").also { deleteMessage(it) }
        val replyIdBelowDeleted = saveReply(messageIds[0], "지운 답글 아래의 답글", parentMessageId = deletedReplyId)

        // When & Then
        (hiddenRootIds + hiddenReplyIds + deletedReplyId + replyIdBelowDeleted + UUID.randomUUID()).forEach { hiddenMessageId ->
            listOf(null, "LINE").forEach { kinds ->
                val page = getPage(size = 2, kinds = kinds, user = viewer, aroundMessageId = hiddenMessageId)
                assertPage(page, contentsOf(2..3), hasPrevious = true, hasNext = false)
            }
            assertEmptyPageWithoutCursors(getPage(kinds = "LINK", user = viewer, aroundMessageId = hiddenMessageId))
        }
        val focusedPage = getPage(size = 2, user = viewer, aroundMessageId = messageIds[0])
        assertPage(focusedPage, contentsOf(1..1), hasPrevious = false, hasNext = true, focusedMessageOf(messageIds[0], "메시지 1"))
    }

    @Test
    @DisplayName("내가 차단한 사람의 답글을 열면 그 묶음의 앞뒤가 오고, 거르기에 가려졌어도 이름과 내용이 가려진다")
    fun getRoomMessages_aroundReplyOfBannedUser_returnsMaskedFocusedMessage() {
        // Given
        val (viewer, bannedUser) = List(2) { userRepository.saveTestUser() }
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val messageId = saveMessages(1..5)[2]
        (0..4).forEach { saveMessage("차단한 사람의 메시지", minute = it, author = bannedUser) }
        val replyId = saveReply(messageId, "답글")
        val bannedReplyId = saveReply(messageId, "차단한 사람의 답글", author = bannedUser, parentMessageId = replyId)

        // When
        val page = getPage(size = 3, user = viewer, aroundMessageId = bannedReplyId)
        val filteredPage = getPage(kinds = "LINK", user = viewer, aroundMessageId = bannedReplyId)

        // Then
        val maskedName = page.path<String>("data.content[1].thread.replies[1].author.name")
        assertThat(maskedName).isNotBlank().isNotEqualTo(bannedUser.name)
        val focusedReply = focusedMessageOf(bannedReplyId, "", messageId) + mapOf("authorName" to maskedName, "isBanned" to true)
        assertPage(page, contentsOf(2..4), hasPrevious = true, hasNext = true, focusedReply)
        assertEmptyPageWithoutCursors(filteredPage, focusedReply + ("isHiddenByFilter" to true))
    }

    @Test
    @DisplayName("커서와 열 메시지를 함께 보내면 커서만 따르고 찾은 메시지는 없다")
    fun getRoomMessages_cursorWithAroundMessage_followsOnlyCursor() {
        // Given
        val messageId = saveMessages(1..20)[1]
        val previousCursor = previousCursorOf(getPage(size = 5))

        // When & Then
        val previousPage = getPage(previousCursor, size = 5, aroundMessageId = messageId)
        assertPage(previousPage, contentsOf(11..15), hasPrevious = true, hasNext = true)
        assertEmptyPageWithoutCursors(getPage("not-a-cursor", aroundMessageId = messageId))
        val focusedPage = getPage(size = 1, aroundMessageId = messageId)
        assertPage(focusedPage, contentsOf(2..2), hasPrevious = true, hasNext = true, focusedMessageOf(messageId, "메시지 2"))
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
        linkId: UUID? = null,
    ): UUID = messageRepository.saveTestRoomMessage(rooms, author, content, createdAtOf(minute), kind, postId, messageId, linkId)

    private fun saveReply(
        messageId: UUID,
        content: String,
        minute: Int = 0,
        author: User = this.author,
        parentMessageId: UUID = messageId,
    ): UUID {
        val reply =
            Message(MessageKind.REPLY, author.id!!, content, emptyList(), parentMessageId, messageId, createdAt = createdAtOf(minute))
        return messageRepository.saveReply(reply).id!!
    }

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
        aroundMessageId: UUID? = null,
    ): ExtractableResponse<Response> {
        val queryParams =
            listOf("cursor" to cursor, "size" to size, "kinds" to kinds, "aroundMessageId" to aroundMessageId)
                .mapNotNull { (name, value) -> value?.let { name to it } }
                .toMap()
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

    // 화면처럼 열 메시지를 둔 채 커서만 바꾼다. 같은 쪽이 되풀이돼도 끝나도록 읽는 횟수를 막는다.
    private fun readToBothEnds(
        page: ExtractableResponse<Response>,
        size: Int,
        aroundMessageId: UUID,
    ): List<String> {
        val previousPages =
            generateSequence(page) { newer -> previousCursorOf(newer)?.let { getPage(it, size, aroundMessageId = aroundMessageId) } }
        val nextPages =
            generateSequence(page) { older ->
                nextCursorOf(older).takeIf { older.path("data.hasNext") }?.let { getPage(it, size, aroundMessageId = aroundMessageId) }
            }
        return (previousPages.take(10).toList().reversed() + nextPages.take(10).drop(1)).flatMap { contentsOf(it) }
    }

    private fun focusedMessageOf(
        messageId: UUID,
        content: String,
        rootMessageId: UUID = messageId,
        isHiddenByFilter: Boolean = false,
    ): Map<String, Any> =
        mapOf(
            "id" to messageId.toString(),
            "rootMessageId" to rootMessageId.toString(),
            "authorName" to author.name,
            "content" to content,
            "isBanned" to false,
            "isHiddenByFilter" to isHiddenByFilter,
        )

    private fun assertPage(
        page: ExtractableResponse<Response>,
        contents: List<String>,
        hasPrevious: Boolean,
        hasNext: Boolean,
        focusedMessage: Map<String, Any>? = null,
    ) {
        assertThat(contentsOf(page)).isEqualTo(contents)
        assertThat(page.path<Map<String, Any?>>("data"))
            .containsEntry("hasPrevious", hasPrevious)
            .containsEntry("hasNext", hasNext)
            .containsEntry("size", contents.size)
            .containsEntry("focusedMessage", focusedMessage)
        assertThat(previousCursorOf(page) != null).isEqualTo(hasPrevious)
        assertThat(nextCursorOf(page)).isNotNull()
    }

    private fun assertEmptyPageWithoutCursors(
        page: ExtractableResponse<Response>,
        focusedMessage: Map<String, Any>? = null,
    ) {
        val emptyPage =
            mapOf(
                "content" to emptyList<Any>(),
                "previousCursor" to null,
                "hasPrevious" to false,
                "nextCursor" to null,
                "hasNext" to false,
                "size" to 0,
                "focusedMessage" to focusedMessage,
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
