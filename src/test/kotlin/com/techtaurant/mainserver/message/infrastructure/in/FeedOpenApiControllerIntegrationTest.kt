package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.application.FeedReadService
import com.techtaurant.mainserver.message.application.MessageReplyWriteService
import com.techtaurant.mainserver.message.dto.CreateMessageReplyRequest
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.FeedPeriod
import com.techtaurant.mainserver.message.enums.FeedSortType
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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("홈 추천 피드 최신순 조회 통합 테스트")
class FeedOpenApiControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var feedReadService: FeedReadService

    @Autowired
    private lateinit var messageReplyWriteService: MessageReplyWriteService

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

    @Test
    @DisplayName("고른 종류만 오고, 답글만 고르면 빈 목록이며, 비워 보내면 생략한 것과 같다")
    fun getFeedMessages_kinds_returnsOnlyChosenKinds() {
        // Given
        val postId = savePost(PostStatusEnum.PUBLISHED)
        val messageId = saveMessage(minute = 40, likeCount = 1)
        val lineId = saveMessage(minute = 30, kind = MessageKind.LINE, postId = postId, likeCount = 2)
        val linkMessageId = saveMessage(minute = 20, kind = MessageKind.LINK, linkId = saveLink(), likeCount = 3)
        val postMessageId = saveMessage(minute = 10, kind = MessageKind.POST, postId = postId, likeCount = 4)
        saveReply(messageId, viewer, minute = 50)
        val everyMessageId = listOf(messageId, lineId, linkMessageId, postMessageId)

        // When & Then
        val messageIdsByKinds =
            mapOf(
                "MESSAGE,LINE" to listOf(messageId, lineId),
                "POST,LINK" to listOf(linkMessageId, postMessageId),
                "MESSAGE,REPLY" to listOf(messageId),
                "REPLY" to emptyList(),
                "" to everyMessageId,
            )
        assertThat(messageIdsByKinds.mapValues { (kinds, _) -> messageIdsOf(getFeed("kinds" to kinds)) }).isEqualTo(messageIdsByKinds)
        assertThat(messageIdsOf(getFeed())).isEqualTo(everyMessageId)
        assertThat(messageIdsOf(getFeed("sort" to "LATEST", "period" to "ALL"))).isEqualTo(everyMessageId)
    }

    @Test
    @DisplayName("기간은 올린 시각이 지금부터 7일, 30일, 365일 안인 메시지만 남기며, 조회순에서도 같다")
    fun getFeedMessages_period_returnsMessagesCreatedWithinHours() {
        // Given
        val messageIds =
            listOf(7L, 30L, 365L).flatMap { days ->
                val periodStart = Instant.now().minus(days, ChronoUnit.DAYS)
                listOf(periodStart.plus(1, ChronoUnit.HOURS), periodStart.minus(1, ChronoUnit.MINUTES)).map { saveMessage(createdAt = it) }
            }

        // When & Then
        val messageCountByPeriod = mapOf("WEEK" to 1, "MONTH" to 3, "YEAR" to 5, "ALL" to 6)
        listOf("LATEST", "VIEW").forEach { sort ->
            messageCountByPeriod.forEach { (period, messageCount) ->
                assertThat(
                    messageIdsOf(getFeed("sort" to sort, "period" to period)),
                ).`as`("$sort $period").isEqualTo(messageIds.take(messageCount))
            }
        }
        assertThat(messageIdsOf(getFeed())).isEqualTo(messageIds)
    }

    @Test
    @DisplayName("추천순은 추천 수가 큰 것부터 오고, 0이거나 0보다 작은 메시지도 나온다")
    fun getFeedMessages_sortLike_returnsMostLikedFirst() {
        // Given
        val messageIds = listOf(3L, 0L, -1L).mapIndexed { index, likeCount -> saveMessage(minute = index * 10L, likeCount = likeCount) }

        // When & Then
        assertThat(messageIdsOf(getFeed("sort" to "LIKE"))).isEqualTo(messageIds)
    }

    @Test
    @DisplayName("댓글순은 답글의 답글까지 센 수가 큰 것부터 온다")
    fun getFeedMessages_sortComment_countsNestedReplies() {
        // Given
        val nestedReplyMessageId = saveMessage(minute = 0)
        val directReplyMessageId = saveMessage(minute = 10)
        val replyId = createReply(nestedReplyMessageId)
        repeat(2) { createReply(replyId) }
        repeat(2) { createReply(directReplyMessageId) }

        // When & Then
        assertThat(messageIdsOf(getFeed("sort" to "COMMENT"))).containsExactly(nestedReplyMessageId, directReplyMessageId)
    }

    @Test
    @DisplayName("조회순은 종류와 상관없이 조회 수가 큰 것부터 오고, 조회 수가 0인 글도 나온다")
    fun getFeedMessages_sortView_returnsMostViewedFirst() {
        // Given
        val viewedPostMessageId =
            saveMessage(minute = 0, kind = MessageKind.POST, postId = savePost(PostStatusEnum.PUBLISHED), viewCount = 5)
        val messageId = saveMessage(minute = 10, viewCount = 3)
        val unviewedPostMessageId = saveMessage(minute = 20, kind = MessageKind.POST, postId = savePost(PostStatusEnum.PUBLISHED))

        // When & Then
        assertThat(messageIdsOf(getFeed("sort" to "VIEW"))).containsExactly(viewedPostMessageId, messageId, unviewedPostMessageId)
    }

    @ParameterizedTest
    @ValueSource(strings = ["LIKE", "COMMENT", "VIEW"])
    @DisplayName("수가 같은 메시지 3개와 0보다 작은 수가 쪽 사이에 걸려도 끝까지 읽으면 최신순이고 빠지거나 겹치지 않는다")
    fun getFeedMessages_sameSortValue_returnsEveryMessageOnce(sort: String) {
        // Given
        fun saveCountedMessage(
            count: Long,
            minute: Long,
            idDigit: Int,
        ) = saveMessage(minute, likeCount = count, replyCount = count, viewCount = count, id = messageIdStartingWith(idDigit))
        val lowestId = saveCountedMessage(count = -2, minute = 40, idDigit = 5)
        val oldestSameCountId = saveCountedMessage(count = -1, minute = 10, idDigit = 8)
        val sameTimeLowerId = saveCountedMessage(count = -1, minute = 20, idDigit = 3)
        val sameTimeHigherId = saveCountedMessage(count = -1, minute = 20, idDigit = 9)
        val highestId = saveCountedMessage(count = 1, minute = 0, idDigit = 1)

        // When
        val pages = mutableListOf(getFeed("sort" to sort, size = 2))
        while (pages.last().path("data.hasNext") && pages.size < 5) {
            pages += getFeed("sort" to sort, cursor = pages.last().path("data.nextCursor"), size = 2)
        }

        // Then
        assertThat(pages.map { messageIdsOf(it) })
            .containsExactly(listOf(highestId, sameTimeHigherId), listOf(sameTimeLowerId, oldestSameCountId), listOf(lowestId))
        assertThat(cursorPartsOf(pages.first()))
            .containsExactly(sort, "-1", createdAtOf(minute = 20).toString(), sameTimeHigherId.toString())
    }

    // 고르지 않은 메시지를 고른 메시지 사이에 둬, 다음 쪽에서 조건을 빠뜨리면 끼어들게 한다.
    @ParameterizedTest
    @EnumSource(FeedSortType::class)
    @DisplayName("종류와 기간을 건 채 끝까지 이어 읽으면 고른 메시지만 빠지거나 겹치지 않고 온다")
    fun getFeedMessages_kindsAndPeriodWhilePaging_returnsEveryMessageOnce(sort: FeedSortType) {
        // Given
        val messageIds =
            (1L..5L).map { day ->
                val createdAt = Instant.now().minus(day, ChronoUnit.DAYS)

                fun saveCounted(
                    createdAt: Instant,
                    kind: MessageKind = MessageKind.MESSAGE,
                    linkId: UUID? = null,
                ) = saveMessage(
                    kind = kind,
                    linkId = linkId,
                    likeCount = -day,
                    replyCount = -day,
                    viewCount = -day,
                    createdAt = createdAt,
                )
                saveCounted(createdAt, MessageKind.LINK, saveLink())
                saveCounted(createdAt.minus(7, ChronoUnit.DAYS))
                saveCounted(createdAt)
            }
        val filters = arrayOf("kinds" to "MESSAGE,LINE", "period" to "WEEK", "sort" to sort.name)

        // When
        val pages = mutableListOf(getFeed(*filters, size = 2))
        while (pages.last().path("data.hasNext") && pages.size < 5) {
            pages += getFeed(*filters, cursor = pages.last().path("data.nextCursor"), size = 2)
        }

        // Then
        assertThat(pages.map { messageIdsOf(it) }).isEqualTo(messageIds.chunked(2))
    }

    // 볼 수 없는 메시지를 볼 수 있는 메시지와 같은 수, 같은 시각에 둬 어느 쪽 경계에서든 끼어들 수 있게 한다.
    @ParameterizedTest
    @EnumSource(FeedSortType::class)
    @DisplayName("차단한 사람이 있는 채 동점, 0, 0보다 작은 수를 끝까지 이어 읽으면 볼 수 있는 메시지만 순서대로 한 번씩 온다")
    fun getFeedMessages_bannedUserWhilePaging_returnsEveryVisibleMessageOnce(sort: FeedSortType) {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val publishedPostId = savePost(PostStatusEnum.PUBLISHED)
        val bannedUserPostId = savePost(PostStatusEnum.PUBLISHED, postAuthor = bannedUser)
        val privatePostId = savePost(PostStatusEnum.PRIVATE)
        val visibleIds =
            listOf(1L, 0L, -1L).flatMap { count ->
                listOf(0L, 10L).flatMap { minute ->
                    fun saveCounted(
                        postId: UUID? = null,
                        messageAuthor: User = author,
                        deletedAt: Instant? = null,
                    ) = saveMessage(
                        minute = minute,
                        author = messageAuthor,
                        kind = if (postId == null) MessageKind.MESSAGE else MessageKind.LINE,
                        postId = postId,
                        likeCount = count,
                        replyCount = count,
                        viewCount = count,
                        deletedAt = deletedAt,
                    )
                    saveCounted(messageAuthor = bannedUser)
                    saveCounted(postId = bannedUserPostId)
                    saveCounted(postId = privatePostId)
                    saveCounted(deletedAt = Instant.now())
                    listOf(saveCounted(), saveCounted(), saveCounted(postId = publishedPostId))
                }
            }
        val countOf =
            mapOf<FeedSortType, (Message) -> Long>(
                FeedSortType.LATEST to { 0 },
                FeedSortType.VIEW to { it.viewCount },
                FeedSortType.LIKE to { it.likeCount },
                FeedSortType.COMMENT to { it.replyCount },
            ).getValue(sort)
        val order = compareByDescending(countOf).thenByDescending { it.createdAt }.thenByDescending { it.id.toString() }
        val expectedIds = messageRepository.findByIds(visibleIds).sortedWith(order).map { it.id }

        // When
        val pages = mutableListOf(getFeed("sort" to sort.name, user = viewer, size = 2))
        while (pages.last().path("data.hasNext") && pages.size <= visibleIds.size) {
            pages += getFeed("sort" to sort.name, user = viewer, cursor = pages.last().path("data.nextCursor"), size = 2)
        }

        // Then
        assertThat(pages.flatMap { messageIdsOf(it) }).isEqualTo(expectedIds)
    }

    @Test
    @DisplayName("다른 정렬에서 받은 커서나 정렬 값이 없거나 숫자가 아닌 커서에는 빈 쪽을 받는다")
    fun getFeedMessages_cursorOfOtherSortOrBrokenSortValue_returnsEmptyPage() {
        // Given
        repeat(3) { saveMessage(minute = it.toLong(), likeCount = it.toLong()) }
        val cursorBySort = listOf("LATEST", "LIKE").associateWith { getFeed("sort" to it, size = 1).path<String>("data.nextCursor") }

        // When & Then
        cursorBySort.forEach { (sort, cursor) -> assertThat(messageIdsOf(getFeed("sort" to sort, cursor = cursor))).hasSize(2) }
        assertEmptyPage(getFeed("sort" to "LIKE", cursor = cursorBySort["LATEST"]))
        assertEmptyPage(getFeed("sort" to "VIEW", cursor = cursorBySort["LIKE"]))
        assertEmptyPage(getFeed(cursor = cursorBySort["LIKE"]))
        val (sort, _, createdAt, id) = cursorPartsOf(getFeed("sort" to "LIKE", size = 1))
        listOf("", "글자", "1.5", "9223372036854775808").forEach { sortValue ->
            assertEmptyPage(getFeed("sort" to "LIKE", cursor = encodeCursor(listOf(sort, sortValue, createdAt, id))))
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = ["kinds|UNKNOWN", "kinds|MESSAGE,UNKNOWN", "sort|UNKNOWN", "sort|UPDATED", "period|DAY"])
    @DisplayName("모르는 종류, 정렬, 기간에는 400을 받는다")
    fun getFeedMessages_unknownFilter_returnsBadRequest(
        name: String,
        value: String,
    ) {
        // When & Then
        given().queryParam(name, value).get("/open-api/feed/messages").then().statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
    }

    // 볼 수 없는 메시지의 수를 가장 크게 둬, 조건을 붙이다 볼 수 있는지를 빠뜨리면 맨 앞에 드러나게 한다.
    @Test
    @DisplayName("정렬, 기간, 종류를 어떻게 섞어도 고른 메시지만 정한 순서로 오고, 볼 수 없는 메시지와 답글은 오지 않는다")
    fun getFeedMessages_everyCombination_returnsSelectedMessagesInOrder() {
        // Given
        val now = Instant.now().truncatedTo(ChronoUnit.MICROS)
        val kinds = MessageKind.entries - MessageKind.REPLY
        val messageIds =
            listOf(1L, 8L, 31L, 366L).flatMap { ageDays -> kinds.map { ageDays to it } }.mapIndexed { index, (ageDays, kind) ->
                saveMessage(
                    kind = kind,
                    postId = if (kind == MessageKind.POST || kind == MessageKind.LINE) savePost(PostStatusEnum.PUBLISHED) else null,
                    linkId = if (kind == MessageKind.LINK) saveLink() else null,
                    likeCount = index * 7 % 5 - 2L,
                    replyCount = index * 3 % 4L,
                    viewCount = index * 5 % 3L,
                    createdAt = now.minus(ageDays, ChronoUnit.DAYS),
                )
            }
        val messages = messageRepository.findByIds(messageIds)
        saveMessage(likeCount = 100, replyCount = 100, viewCount = 100, createdAt = now, deletedAt = now)
        val privatePostId = savePost(PostStatusEnum.PRIVATE)
        saveMessage(
            kind = MessageKind.LINE,
            postId = privatePostId,
            likeCount = 100,
            replyCount = 100,
            viewCount = 100,
            createdAt = now,
        )
        saveReply(messageIds.first(), viewer, minute = 0)

        // When & Then
        val sortValues =
            mapOf<
                String,
                (
                    Message,
                ) -> Long,
            >("LATEST" to { 0 }, "VIEW" to { it.viewCount }, "LIKE" to { it.likeCount }, "COMMENT" to { it.replyCount })
        val daysByPeriod = mapOf("WEEK" to 7L, "MONTH" to 30L, "YEAR" to 365L, "ALL" to 1000L)
        for ((sort, sortValue) in sortValues) {
            val newestFirst = compareByDescending(sortValue).thenByDescending { it.createdAt }.thenByDescending { it.id.toString() }
            for ((period, days) in daysByPeriod) {
                val periodMessages = messages.filter { it.createdAt > now.minus(days, ChronoUnit.DAYS) }.sortedWith(newestFirst)
                for (kind in kinds) {
                    val page = getFeed("sort" to sort, "period" to period, "kinds" to kind.name)
                    assertThat(
                        messageIdsOf(page),
                    ).`as`("$sort $period $kind").isEqualTo(periodMessages.filter { it.kind == kind }.map { it.id })
                }
                assertThat(
                    messageIdsOf(getFeed("sort" to sort, "period" to period)),
                ).`as`("$sort $period").isEqualTo(periodMessages.map { it.id })
            }
        }
    }

    // 최신순 색인은 id까지 정렬돼 있어, 색인으로 읽으면 ORDER BY에 id가 없어도 순서가 맞는다. 색인을 끄고 읽는다.
    @ParameterizedTest
    @EnumSource(FeedSortType::class)
    @DisplayName("정렬 값과 올린 시각이 같은 메시지는 색인을 쓰지 않아도 id의 내림차순으로 온다")
    fun getFeedMessages_sameSortValueAndCreatedAtWithoutIndex_returnsIdDescending(sort: FeedSortType) {
        // Given
        val messageIds = listOf(3, 9, 1, 6, 8).associateWith { saveMessage(minute = 0, id = messageIdStartingWith(it)) }

        // When
        val page =
            transactionTemplate.execute {
                listOf("enable_indexscan", "enable_bitmapscan").forEach { jdbcTemplate.execute("SET LOCAL $it = off") }
                feedReadService.getFeedMessages(
                    viewerId = null,
                    kinds = null,
                    sort = sort,
                    period = FeedPeriod.ALL,
                    cursor = null,
                    size = 5,
                )
            }!!

        // Then
        assertThat(page.content.map { it.message.id }).isEqualTo(listOf(9, 8, 6, 3, 1).map { messageIds.getValue(it) })
    }

    @Test
    @DisplayName("답글 단 사람은 마지막 답글이 아니라 처음 단 답글의 순서로 온다")
    fun getFeedMessages_repeatedReplyAuthors_ignoresLastReply() {
        // Given
        val (first, second, third) = List(3) { userRepository.saveTestUser() }
        val messageId = saveMessage(minute = 0)
        listOf(first to 10L, second to 20L, third to 30L, second to 40L, first to 50L, third to 60L)
            .forEach { (replyAuthor, minute) -> saveReply(messageId, replyAuthor, minute) }

        // When & Then
        assertThat(replyAuthorsOf(getFeed())).containsExactly(listOf(first, second, third).map { userSummaryBodyOf(it) })
    }

    private fun saveMessage(
        minute: Long = 0,
        author: User = this.author,
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
        linkId: UUID? = null,
        roomIds: List<UUID> = emptyList(),
        likeCount: Long = 0,
        replyCount: Long = 0,
        viewCount: Long = 0,
        createdAt: Instant = createdAtOf(minute),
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
                likeCount = likeCount,
                replyCount = replyCount,
                viewCount = viewCount,
                deletedAt = deletedAt,
                createdAt = createdAt,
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

    private fun createReply(parentMessageId: UUID): UUID =
        messageReplyWriteService.createReply(viewer.id!!, parentMessageId, CreateMessageReplyRequest(content = "답글")).id

    private fun saveLink(): UUID =
        linkRepository.save(Link(title = "링크", url = "https://example.com/${UUID.randomUUID()}", summary = "요약")).id!!

    private fun savePost(
        status: PostStatusEnum,
        postAuthor: User = author,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = postAuthor, status = status)).id!!

    // DB가 저장하는 자릿수를 모두 채워, 커서가 시각을 줄여 담으면 이어 읽을 때 드러나게 한다.
    private fun createdAtOf(minute: Long): Instant = Instant.parse("2026-12-01T10:00:00.123456Z").plusSeconds(minute * 60)

    private fun encodeCursor(cursorParts: List<String>): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(cursorParts.joinToString("|").toByteArray())

    private fun cursorPartsOf(page: ExtractableResponse<Response>): List<String> =
        String(Base64.getUrlDecoder().decode(page.path<String>("data.nextCursor"))).split("|")

    private fun assertEmptyPage(page: ExtractableResponse<Response>) {
        assertThat(page.path<Map<String, Any?>>("data"))
            .isEqualTo(mapOf("content" to emptyList<Any>(), "nextCursor" to null, "hasNext" to false, "size" to 0))
    }

    private fun getFeed(
        vararg filters: Pair<String, String>,
        user: User? = null,
        cursor: String? = null,
        size: Int? = null,
    ): ExtractableResponse<Response> {
        val queryParams = listOfNotNull(cursor?.let { "cursor" to it }, size?.let { "size" to it }).toMap() + filters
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
