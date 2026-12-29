package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.organization.userSummaryBodyOf
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("홈 추천 피드 최신순 조회 통합 테스트")
class FeedOpenApiControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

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
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val author by lazy { userRepository.saveTestUser() }
    private val viewer by lazy { userRepository.saveTestUser() }

    // 저장한 순서와 올린 시각의 순서를 다르게 둬, id나 저장한 순서로 놓은 목록이 우연히 맞지 않게 한다.
    @Test
    @DisplayName("메시지, 링크, 줄 댓글, 블로그 글이 올린 시각의 최신순으로 한 번씩 오고 답글은 오지 않으며, 메시지는 한 건 조회와 같은 모양이다")
    fun getFeedMessages_everyKindAndReply_returnsRootMessagesNewestFirst() {
        // Given
        val postId = savePost(PostStatusEnum.PUBLISHED)
        val linkId = linkRepository.save(Link(title = "링크", url = "https://example.com", summary = "요약")).id
        val roomIds = listOf("Kotlin", "Linux").map { tagRepository.saveTestRoom(it).id!! }
        val lineId = saveMessage(minute = 20, kind = MessageKind.LINE, postId = postId)
        val postMessageId = saveMessage(minute = 40, kind = MessageKind.POST, postId = postId)
        val messageId = saveMessage(minute = 10, roomIds = roomIds)
        val linkMessageId = saveMessage(minute = 30, kind = MessageKind.LINK, linkId = linkId)
        saveReply(messageId, viewer, minute = 50)
        jdbcTemplate.update(
            """
            INSERT INTO message_like_log (id, message_id, user_id, is_liked, created_at_utc, updated_at_utc)
            VALUES (gen_random_uuid(), ?, ?, true, now(), now())
            """.trimIndent(),
            linkMessageId,
            viewer.id,
        )

        // When
        val page = getFeed(user = viewer)

        // Then
        val messageIds = listOf(postMessageId, linkMessageId, lineId, messageId)
        assertThat(messageIdsOf(page)).isEqualTo(messageIds)
        assertThat(messageIdsOf(getFeed())).isEqualTo(messageIds)
        assertThat(page.path<List<Map<String, Any?>>>("data.content.message")).isEqualTo(messageIds.map { getMessage(it, viewer) })
        assertThat(page.path<List<String>>("data.content.message.likeStatus")).containsExactly("NONE", "LIKE", "NONE", "NONE")
    }

    @Test
    @DisplayName("올린 시각이 같은 메시지 3개가 쪽 사이에 걸려도 끝까지 읽으면 빠지거나 겹치는 메시지가 없다")
    fun getFeedMessages_sameCreatedAt_returnsEveryMessageOnce() {
        // Given
        val (lowestId, highestId, middleId) = listOf(3, 9, 6).map { saveMessage(minute = 10, id = messageIdStartingWith(it)) }
        val newerId = saveMessage(minute = 20, id = messageIdStartingWith(1))
        val olderId = saveMessage(minute = 0, id = messageIdStartingWith(8))

        // When
        val pages = mutableListOf(getFeed(size = 2))
        while (pages.last().path("data.hasNext") && pages.size < 5) {
            pages += getFeed(cursor = pages.last().path("data.nextCursor"), size = 2)
        }

        // Then
        assertThat(pages.map { messageIdsOf(it) })
            .containsExactly(listOf(newerId, highestId), listOf(middleId, lowestId), listOf(olderId))
        assertThat(pages.map { it.path<Int>("data.size") }).containsExactly(2, 2, 1)
        assertThat(pages.last().path<String?>("data.nextCursor")).isNull()
        assertThat(getFeed(size = 5).path<Map<String, Any?>>("data")).containsEntry("hasNext", false).containsEntry("nextCursor", null)
    }

    @Test
    @DisplayName("지운 메시지, 비공개로 바꾼 글의 대표 메시지와 줄 댓글은 글쓴이에게도 나오지 않는다")
    fun getFeedMessages_deletedOrPrivatePost_omitsMessages() {
        // Given
        val messageId = saveMessage(minute = 0)
        val privatePostId = savePost(PostStatusEnum.PRIVATE)
        saveMessage(minute = 10, deletedAt = Instant.now())
        saveMessage(minute = 20, kind = MessageKind.POST, postId = privatePostId)
        saveMessage(minute = 30, kind = MessageKind.LINE, postId = privatePostId, author = viewer)

        // When & Then
        listOf(null, viewer, author).forEach { assertThat(messageIdsOf(getFeed(user = it))).containsExactly(messageId) }
    }

    @Test
    @DisplayName("내가 차단한 사람의 메시지는 나오지 않고, 로그인하지 않으면 나온다")
    fun getFeedMessages_bannedAuthor_omitsOnlyForViewer() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val messageId = saveMessage(minute = 0)
        val bannedMessageId = saveMessage(minute = 10, author = bannedUser)

        // When & Then
        assertThat(messageIdsOf(getFeed(user = viewer))).containsExactly(messageId)
        assertThat(messageIdsOf(getFeed())).containsExactly(bannedMessageId, messageId)
    }

    @Test
    @DisplayName("답글 단 사람이 처음 단 순서로 오고 답글이 없으면 빈 배열이며, 내가 차단한 사람은 빠져도 답글 수는 그대로다")
    fun getFeedMessages_replyAuthors_returnsFirstReplyOrder() {
        // Given
        val (lateAuthor, earlyAuthor) = List(2) { userRepository.saveTestUser() }
        userBanRepository.save(UserBan(user = viewer, bannedUser = earlyAuthor))
        val messageId = saveMessage(minute = 10, replyCount = 3)
        saveMessage(minute = 0)
        saveReply(messageId, lateAuthor, minute = 30)
        saveReply(messageId, earlyAuthor, minute = 20)
        saveReply(messageId, earlyAuthor, minute = 40)

        // When
        val page = getFeed()
        val pageForViewer = getFeed(user = viewer)

        // Then
        assertThat(replyAuthorsOf(page)).containsExactly(listOf(earlyAuthor, lateAuthor).map { userSummaryBodyOf(it) }, emptyList())
        assertThat(replyAuthorsOf(pageForViewer)).containsExactly(listOf(userSummaryBodyOf(lateAuthor)), emptyList())
        listOf(page, pageForViewer).forEach { assertThat(replyCountsOf(it)).containsExactly(3, 0) }
    }

    @Test
    @DisplayName("읽을 수 없는 커서나 모르는 정렬 이름의 커서에는 빈 쪽을, 범위를 벗어난 크기에는 400을 받는다")
    fun getFeedMessages_invalidRequest_returnsEmptyPageOrError() {
        // Given
        val olderId = saveMessage(minute = 0)
        val newerId = saveMessage(minute = 10)

        // When
        val cursor = getFeed(size = 1).path<String?>("data.nextCursor").orEmpty()

        // Then
        val cursorParts = String(Base64.getUrlDecoder().decode(cursor)).split("|")
        assertThat(cursorParts).hasSize(4).startsWith("LATEST").endsWith(createdAtOf(minute = 10).toString(), newerId.toString())
        assertThat(messageIdsOf(getFeed(cursor = cursor))).containsExactly(olderId)

        // 뒤의 두 시각은 Instant로는 읽히지만 PostgreSQL의 TIMESTAMPTZ가 담을 수 없다.
        val cursorPartsWithUnreadableTime =
            listOf("시각", "+300000-01-01T00:00:00Z", "-10000-01-01T00:00:00Z").map { cursorParts.take(2) + it + cursorParts.last() }
        val unreadableCursors =
            listOf(
                listOf("UNKNOWN") + cursorParts.drop(1),
                cursorParts.dropLast(1),
                cursorParts.dropLast(1) + "id",
                *cursorPartsWithUnreadableTime.toTypedArray(),
            ).map { encodeCursor(it) }
        (unreadableCursors + "읽을 수 없는 커서" + UUID.randomUUID().toString()).forEach {
            assertThat(getFeed(cursor = it).path<Map<String, Any?>>("data"))
                .isEqualTo(mapOf("content" to emptyList<Any>(), "nextCursor" to null, "hasNext" to false, "size" to 0))
        }
        listOf(0, 101).forEach {
            given().queryParam("size", it).get("/open-api/feed/messages").then().statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        }
        assertThat(messageIdsOf(getFeed(size = 100))).hasSize(2)
    }

    @Test
    @DisplayName("메시지가 5개일 때와 20개가 넘을 때 SQL 수가 같고, 크기를 적지 않으면 20개가 온다")
    fun getFeedMessages_moreMessages_keepsStatementCount() {
        // Given
        val reader = viewer

        // When
        val statementCounts =
            listOf(5 to 5, 16 to 20).map { (addedMessages, expectedMessages) ->
                repeat(addedMessages) {
                    val room = tagRepository.saveTestRoom("방-${UUID.randomUUID()}")
                    val messageId = saveMessage(minute = 0, author = userRepository.saveTestUser(), roomIds = listOf(room.id!!))
                    saveReply(messageId, userRepository.saveTestUser(), minute = 1)
                }
                sqlStatementCounter.countStatements { assertThat(messageIdsOf(getFeed(user = reader))).hasSize(expectedMessages) }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    // 메시지를 읽은 뒤 방을 읽는 조회에서 요청을 세우고, 그 사이에 답글을 달고 글을 비공개로 바꿔 고친다.
    @Test
    @DisplayName("피드를 읽는 사이에 답글이 달리고 글이 비공개로 바뀌어 고쳐져도 모두 읽기 시작한 시점의 값이다")
    fun getFeedMessages_changedWhileReading_returnsSingleSnapshot() {
        // Given
        val messageId = saveMessage(minute = 0)
        val replyAuthor = viewer
        val postId = savePost(PostStatusEnum.PUBLISHED)
        saveMessage(minute = 20, kind = MessageKind.POST, postId = postId)

        // When
        val request =
            transactionTemplate.execute {
                jdbcTemplate.execute("LOCK TABLE message_rooms IN ACCESS EXCLUSIVE MODE")
                val request = CompletableFuture.supplyAsync { getFeed() }
                awaitRequestWaitingForThisTransaction(request)
                saveReply(messageId, replyAuthor, minute = 10)
                jdbcTemplate.update("UPDATE messages SET reply_count = 1 WHERE id = ?", messageId)
                jdbcTemplate.update("UPDATE posts SET status = 'PRIVATE', content = '비공개로 고친 본문' WHERE id = ?", postId)
                request
            }!!
        val pageWhileChanging = request.get(10, TimeUnit.SECONDS)
        val nextPage = getFeed()

        // Then
        assertThat(replyCountsOf(pageWhileChanging)).containsExactly(0, 0)
        assertThat(replyAuthorsOf(pageWhileChanging)).containsExactly(emptyList(), emptyList())
        assertThat(pageWhileChanging.path<String>("data.content[0].message.post.contentPreview")).isEqualTo("본문")
        assertThat(replyCountsOf(nextPage)).containsExactly(1)
        assertThat(replyAuthorsOf(nextPage)).containsExactly(listOf(userSummaryBodyOf(replyAuthor)))
    }

    private fun saveMessage(
        minute: Long,
        author: User = this.author,
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
        linkId: UUID? = null,
        roomIds: List<UUID> = emptyList(),
        replyCount: Long = 0,
        deletedAt: Instant? = null,
        id: UUID? = null,
    ): UUID {
        val message =
            Message(
                kind = kind,
                authorId = author.id!!,
                content = "본문",
                postId = postId,
                linkId = linkId,
                replyCount = replyCount,
                deletedAt = deletedAt,
                createdAt = createdAtOf(minute),
            )
        message.id = id
        return messageRepository.saveRootMessage(message, roomIds).id!!
    }

    private fun messageIdStartingWith(digit: Int): UUID = UUID.fromString("${digit}0000000-0000-7000-8000-000000000000")

    private fun saveReply(
        messageId: UUID,
        author: User,
        minute: Long,
    ) {
        messageRepository.saveReply(
            Message(
                kind = MessageKind.REPLY,
                authorId = author.id!!,
                content = "답글",
                parentMessageId = messageId,
                rootMessageId = messageId,
                createdAt = createdAtOf(minute),
            ),
        )
    }

    private fun savePost(status: PostStatusEnum): UUID =
        postRepository.save(Post(title = "글", content = "본문", author = author, status = status)).id!!

    // DB가 저장하는 자릿수를 모두 채워, 커서가 시각을 줄여 담으면 이어 읽을 때 드러나게 한다.
    private fun createdAtOf(minute: Long): Instant = Instant.parse("2026-12-01T10:00:00.123456Z").plusSeconds(minute * 60)

    private fun encodeCursor(cursorParts: List<String>): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(cursorParts.joinToString("|").toByteArray())

    private fun getFeed(
        user: User? = null,
        cursor: String? = null,
        size: Int? = null,
    ): ExtractableResponse<Response> {
        val queryParams = listOfNotNull(cursor?.let { "cursor" to it }, size?.let { "size" to it }).toMap()
        val response = jwtTokenProvider.requestAs(user).queryParams(queryParams).get("/open-api/feed/messages")
        return response.then().statusCode(HttpStatus.OK.value()).extract()
    }

    private fun getMessage(
        messageId: UUID,
        user: User,
    ): Map<String, Any?> = jwtTokenProvider.requestAs(user).get("/open-api/messages/{messageId}", messageId).then().extract().path("data")

    private fun messageIdsOf(page: ExtractableResponse<Response>): List<UUID> =
        page.path<List<String>>("data.content.message.id").map { UUID.fromString(it) }

    private fun replyAuthorsOf(page: ExtractableResponse<Response>): List<List<Map<String, String?>>> =
        page.path("data.content.replyAuthors")

    private fun replyCountsOf(page: ExtractableResponse<Response>): List<Int> = page.path("data.content.message.replyCount")

    // 방을 읽지 않고 끝난 요청은 기다리지 않으므로 끝난 것도 확인한다.
    private fun awaitRequestWaitingForThisTransaction(request: CompletableFuture<*>) {
        await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until {
            request.isDone ||
                jdbcTemplate.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid)))",
                    Boolean::class.java,
                ) == true
        }
    }
}
