package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

private const val USER_REPLIES_PATH = "/open-api/users/{userId}/replies"

@DisplayName("사용자가 단 답글 목록 통합 테스트")
class UserReplyThreadIntegrationTest : IntegrationTest() {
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
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val replier by lazy { userRepository.saveTestUser() }
    private val other by lazy { userRepository.saveTestUser() }
    private val viewer by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("세 단으로 이어진 답글의 마지막을 썼으면 맨 위 메시지와 위에서 아래 순서의 답글 세 개가 한 건 조회와 같은 모양으로 온다")
    fun getUserReplies_thirdLevelReply_returnsRootAndReplyLine() {
        // Given
        val messageId = saveMessage()
        val firstReplyId = saveReply(messageId, minute = 10, author = other)
        val secondReplyId = saveReply(messageId, minute = 20, author = viewer, parentMessageId = firstReplyId)
        val replyId = saveReply(messageId, minute = 30, parentMessageId = secondReplyId)
        saveMessage(author = replier, minute = 40)

        // When
        val page = getPage()

        // Then
        val replyIds = listOf(firstReplyId, secondReplyId, replyId)
        assertThat(threadsOf(page)).containsExactly(messageId to replyIds)
        assertThat(page.path<Map<String, Any?>>("data.content[0]"))
            .isEqualTo(mapOf("message" to getMessage(messageId), "replies" to replyIds.map { getMessage(it) }))
        assertThat(page.path<Map<String, Any?>>("data"))
            .containsEntry("hasNext", false).containsEntry("nextCursor", null).containsEntry("size", 1)
    }

    @Test
    @DisplayName("내 답글 아래와 옆에 달린 다른 답글은 오지 않는다")
    fun getUserReplies_surroundingReplies_omitsRepliesOutsideLine() {
        // Given
        val messageId = saveMessage()
        val parentReplyId = saveReply(messageId, minute = 10, author = other)
        val replyId = saveReply(messageId, minute = 20, parentMessageId = parentReplyId)
        saveReply(messageId, minute = 30, author = other, parentMessageId = replyId)
        saveReply(messageId, minute = 40, author = other, parentMessageId = parentReplyId)
        saveReply(messageId, minute = 50, author = other)

        // When
        val page = getPage()

        // Then
        assertThat(threadsOf(page)).containsExactly(messageId to listOf(parentReplyId, replyId))
    }

    // 나중 답글을 먼저 저장하고 다른 대화의 맨 위 메시지를 더 새것으로 둬, 저장한 순서나 맨 위 메시지의 시각으로 놓은 목록을 가려낸다.
    @Test
    @DisplayName("한 대화에 두 번 답하면 항목이 두 개이고, 맨 위 메시지의 시각과 상관없이 나중에 쓴 답글이 앞이다")
    fun getUserReplies_twoRepliesInConversation_ordersByReplyTime() {
        // Given
        val messageId = saveMessage(minute = 0)
        val sharedReplyId = saveReply(messageId, minute = 5, author = other)
        val laterReplyId = saveReply(messageId, minute = 30, parentMessageId = sharedReplyId)
        val earlierReplyId = saveReply(messageId, minute = 10, parentMessageId = sharedReplyId)
        val newerMessageId = saveMessage(minute = 15)
        val middleReplyId = saveReply(newerMessageId, minute = 20)

        // When
        val page = getPage()

        // Then
        assertThat(threadsOf(page)).containsExactly(
            messageId to listOf(sharedReplyId, laterReplyId),
            newerMessageId to listOf(middleReplyId),
            messageId to listOf(sharedReplyId, earlierReplyId),
        )
    }

    @Test
    @DisplayName("맨 위 메시지부터 지운 대화와 내 답글의 바로 위 답글부터 지운 대화는 오지 않는다")
    fun getUserReplies_deletedConversation_omitsItems() {
        // Given
        val deletedMessageId = saveMessage(deletedAt = Instant.now())
        saveReply(deletedMessageId, minute = 10, deletedAt = Instant.now())
        val messageId = saveMessage()
        val deletedReplyId = saveReply(messageId, minute = 20, author = other, deletedAt = Instant.now())
        saveReply(messageId, minute = 30, parentMessageId = deletedReplyId, deletedAt = Instant.now())
        val replyId = saveReply(messageId, minute = 40)

        // When
        val page = getPage()

        // Then
        assertThat(threadsOf(page)).containsExactly(messageId to listOf(replyId))
    }

    @Test
    @DisplayName("차단한 사람의 사이 답글은 내용이 가려진 채 남고, 차단한 사람이 시작한 대화는 빠지며, 답글을 쓴 사람을 차단하면 빈 쪽이 온다")
    fun getUserReplies_bannedUsers_masksMiddleReplyAndOmitsItems() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val messageId = saveMessage()
        val bannedReplyId = saveReply(messageId, minute = 10, author = bannedUser)
        val replyId = saveReply(messageId, minute = 30, parentMessageId = bannedReplyId, content = "내 답글")
        val bannedMessageId = saveMessage(author = bannedUser)
        val replyIdToBanned = saveReply(bannedMessageId, minute = 20)

        // When
        val anonymousPage = getPage()
        val viewerPage = getPage(reader = viewer)
        userBanRepository.save(UserBan(user = viewer, bannedUser = replier))
        val replierBannedPage = getPage(reader = viewer)

        // Then
        assertThat(threadsOf(anonymousPage))
            .containsExactly(messageId to listOf(bannedReplyId, replyId), bannedMessageId to listOf(replyIdToBanned))
        assertThat(threadsOf(viewerPage)).containsExactly(messageId to listOf(bannedReplyId, replyId))
        assertThat(viewerPage.path<List<Boolean>>("data.content[0].replies.isBanned")).containsExactly(true, false)
        assertThat(viewerPage.path<List<String>>("data.content[0].replies.content")).containsExactly("", "내 답글")
        assertEmptyPage(replierBannedPage)
    }

    @Test
    @DisplayName("글에 단 댓글은 글의 대표 메시지와 함께 오고, 글을 비공개로 바꾸면 글쓴이에게도 오지 않는다")
    fun getUserReplies_commentOnPost_followsPostVisibility() {
        // Given
        val post = Post(title = "글", content = "본문", author = other, status = PostStatusEnum.PUBLISHED)
        val postId = postRepository.save(post).id!!
        val messageId = saveMessage(kind = MessageKind.POST, postId = postId)
        val replyId = saveReply(messageId, minute = 10)

        // When
        val publishedPage = getPage()
        jdbcTemplate.update("UPDATE posts SET status = 'PRIVATE' WHERE id = ?", postId)

        // Then
        assertThat(threadsOf(publishedPage)).containsExactly(messageId to listOf(replyId))
        assertThat(publishedPage.path<List<String>>("data.content.message.kind")).containsExactly("POST")
        listOf(null, other, replier).forEach { assertEmptyPage(getPage(reader = it)) }
    }

    @Test
    @DisplayName("25단째 답글은 바로 위 20개까지만 함께 오고, 같은 줄의 21단째 답글은 첫 답글부터 모두 온다")
    fun getUserReplies_deepReply_keepsNearestTwentyAncestors() {
        // Given
        val messageId = saveMessage()
        val replyIds = mutableListOf<UUID>()
        (1..25).forEach { depth ->
            val author = if (depth == 21 || depth == 25) replier else other
            replyIds += saveReply(messageId, depth.toLong(), author, replyIds.lastOrNull() ?: messageId)
        }

        // When
        val page = getPage()

        // Then
        assertThat(threadsOf(page)).containsExactly(messageId to replyIds.subList(4, 25), messageId to replyIds.subList(0, 21))
    }

    @Test
    @DisplayName("답글이 1개일 때와 20개일 때 SQL 수가 같다")
    fun getUserReplies_moreReplies_keepsStatementCount() {
        // Given
        val reader = viewer

        // When
        val statementCounts =
            listOf(1..1, 2..20).map { depths ->
                // 첫 항목부터 사이 답글이 있어야 부모를 찾는 조회가 두 번의 읽기에 똑같이 들어간다.
                depths.forEach { saveReplyAtDepth(it + 1) }
                sqlStatementCounter.countStatements { assertThat(threadsOf(getPage(reader = reader))).hasSize(depths.last) }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    // 새 답글일수록 id를 작게 둬 id만으로 놓은 순서를 가려내고, 섞어 저장해 저장한 순서도 가려낸다.
    @Test
    @DisplayName("쓴 시각이 같은 답글이 쪽 사이에 걸린 21개를 끝까지 읽으면 시각이 같을 때 id가 큰 것부터 한 번씩 오고, 크기를 적지 않으면 20개가 온다")
    fun getUserReplies_sameCreatedAt_returnsEveryReplyOnce() {
        // Given
        val messageId = saveMessage()
        val (newerNumbers, olderNumbers) = listOf(1..11, 12..21)
        (newerNumbers + olderNumbers).sortedBy { it * 8 % 21 }.forEach {
            saveReply(messageId, minute = if (it in newerNumbers) 20 else 10, id = replyIdOf(it))
        }
        // 통계가 없으면 PostgreSQL이 색인 순서로 읽어, 정렬에서 id를 빠뜨린 조회도 맞는 순서로 온다.
        jdbcTemplate.execute("ANALYZE messages")

        // When
        val firstPage = getPage()
        val lastPage = getPage(cursor = firstPage.path<String?>("data.nextCursor").orEmpty())
        val smallPages =
            generateSequence(getPage(size = 5)) { page ->
                page.path<String?>("data.nextCursor")?.let { getPage(cursor = it, size = 5) }
            }.take(6).toList()

        // Then
        val replyIds = (newerNumbers.reversed() + olderNumbers.reversed()).map { replyIdOf(it) }
        assertThat(listOf(firstPage, lastPage).map { lastReplyIdsOf(it) }).isEqualTo(replyIds.chunked(20))
        assertThat(firstPage.path<Map<String, Any?>>("data")).containsEntry("hasNext", true).containsEntry("size", 20)
        assertThat(lastPage.path<Map<String, Any?>>("data"))
            .containsEntry("hasNext", false).containsEntry("nextCursor", null).containsEntry("size", 1)
        assertThat(smallPages.map { lastReplyIdsOf(it) }).isEqualTo(replyIds.chunked(5))
        assertThat(getPage(size = 21).path<Map<String, Any?>>("data")).containsEntry("hasNext", false).containsEntry("nextCursor", null)
    }

    @Test
    @DisplayName("없는 사용자와 읽을 수 없는 커서에는 빈 쪽을, 1~100을 벗어난 크기에는 400을 받는다")
    fun getUserReplies_invalidRequest_returnsEmptyPageOrError() {
        // Given
        val messageId = saveMessage()
        val replyId = saveReply(messageId, minute = 10)

        // When & Then
        assertThat(lastReplyIdsOf(getPage(size = 100))).containsExactly(replyId)
        assertEmptyPage(getPage(userId = UUID.randomUUID()))
        assertEmptyPage(getPage(cursor = "not-a-cursor"))
        listOf(0, 101).forEach {
            given().queryParam("size", it).get(USER_REPLIES_PATH, replier.id).then().statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        }
    }

    private fun saveMessage(
        author: User = other,
        minute: Long = 0,
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
        deletedAt: Instant? = null,
    ): UUID {
        val message = Message(kind, author.id!!, "본문", postId = postId, deletedAt = deletedAt, createdAt = createdAtOf(minute))
        return messageRepository.saveRootMessage(message, emptyList()).id!!
    }

    private fun saveReply(
        messageId: UUID,
        minute: Long,
        author: User = replier,
        parentMessageId: UUID = messageId,
        content: String = "본문",
        deletedAt: Instant? = null,
        id: UUID? = null,
    ): UUID {
        val reply =
            Message(
                kind = MessageKind.REPLY,
                authorId = author.id!!,
                content = content,
                parentMessageId = parentMessageId,
                rootMessageId = messageId,
                deletedAt = deletedAt,
                createdAt = createdAtOf(minute),
            )
        reply.id = id
        return messageRepository.saveReply(reply).id!!
    }

    private fun saveReplyAtDepth(depth: Int) {
        val messageId = saveMessage()
        var parentMessageId = messageId
        repeat(depth - 1) { parentMessageId = saveReply(messageId, minute = 1, author = other, parentMessageId = parentMessageId) }
        saveReply(messageId, minute = 2, parentMessageId = parentMessageId)
    }

    // DB가 저장하는 자릿수를 모두 채워, 커서가 시각을 줄여 담으면 이어 읽을 때 드러나게 한다.
    private fun createdAtOf(minute: Long): Instant = Instant.parse("2026-12-01T10:00:00.123456Z").plusSeconds(minute * 60)

    private fun replyIdOf(number: Int): UUID = UUID.fromString("00000000-0000-7000-8000-%012d".format(number))

    private fun getPage(
        userId: UUID = replier.id!!,
        reader: User? = null,
        cursor: String? = null,
        size: Int? = null,
    ): ExtractableResponse<Response> {
        val queryParams = listOfNotNull(cursor?.let { "cursor" to it }, size?.let { "size" to it }).toMap()
        val response = jwtTokenProvider.requestAs(reader).queryParams(queryParams).get(USER_REPLIES_PATH, userId)
        return response.then().statusCode(HttpStatus.OK.value()).extract()
    }

    private fun getMessage(messageId: UUID): Map<String, Any?> =
        given().get("/open-api/messages/{messageId}", messageId).then().statusCode(HttpStatus.OK.value()).extract().path("data")

    private fun threadsOf(page: ExtractableResponse<Response>): List<Pair<UUID, List<UUID>>> {
        val messageIds = page.path<List<String>>("data.content.message.id").map { UUID.fromString(it) }
        val replyIdLists = page.path<List<List<String>>>("data.content.replies.id").map { ids -> ids.map { UUID.fromString(it) } }
        return messageIds.zip(replyIdLists)
    }

    private fun lastReplyIdsOf(page: ExtractableResponse<Response>): List<UUID> = threadsOf(page).map { (_, replyIds) -> replyIds.last() }

    private fun assertEmptyPage(page: ExtractableResponse<Response>) {
        assertThat(page.path<Map<String, Any?>>("data"))
            .isEqualTo(mapOf("content" to emptyList<Any>(), "nextCursor" to null, "hasNext" to false, "size" to 0))
    }
}
