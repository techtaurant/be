package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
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
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

private const val USER_MESSAGES_PATH = "/open-api/users/{userId}/messages"

@DisplayName("사용자가 올린 메시지 목록 통합 테스트")
class UserMessageOpenApiControllerIntegrationTest : IntegrationTest() {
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
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val author by lazy { userRepository.saveTestUser() }
    private val viewer by lazy { userRepository.saveTestUser() }

    // 저장한 순서와 올린 시각의 순서를 다르게 둬, id나 저장한 순서로 놓은 목록이 우연히 맞지 않게 한다.
    @Test
    @DisplayName("그 사람의 메시지, 링크, 줄 댓글만 올린 시각의 최신순으로 한 번씩 오고, 답글이 달려도 순서는 그대로이며, 한 건 조회와 같은 모양이다")
    fun getUserMessages_everyKind_returnsMessagesOfUserNewestFirst() {
        // Given
        val postId = savePost(author, PostStatusEnum.PUBLISHED)
        val linkId = linkRepository.save(Link(title = "링크", url = "https://example.com", summary = "요약")).id
        val roomIds = listOf("Kotlin", "Linux").map { tagRepository.saveTestRoom(it).id!! }
        val lineId = saveMessage(minute = 20, kind = MessageKind.LINE, postId = postId)
        val messageId = saveMessage(minute = 10, roomIds = roomIds)
        val linkMessageId = saveMessage(minute = 30, kind = MessageKind.LINK, linkId = linkId)
        saveMessage(minute = 40, kind = MessageKind.POST, postId = postId)
        saveMessage(minute = 50, author = viewer)
        jdbcTemplate.insertTestMessage(author, parentMessageId = messageId)

        // When
        val page = getPage()

        // Then
        val messageIds = listOf(linkMessageId, lineId, messageId)
        val messages = messageIds.map { given().get("/open-api/messages/{messageId}", it).then().extract().path<Map<String, Any?>>("data") }
        assertThat(messageIdsOf(page)).isEqualTo(messageIds)
        assertThat(page.path<List<Map<String, Any?>>>("data.content")).isEqualTo(messages)
    }

    @Test
    @DisplayName("지운 메시지와 비공개 글에 단 줄 댓글은 글쓴이 본인에게도 나오지 않고, 공개 글에 단 줄 댓글은 나온다")
    fun getUserMessages_deletedOrPrivatePost_omitsMessages() {
        // Given
        val lineId = saveMessage(minute = 0, kind = MessageKind.LINE, postId = savePost(author, PostStatusEnum.PUBLISHED))
        saveMessage(minute = 10, kind = MessageKind.LINE, postId = savePost(author, PostStatusEnum.PRIVATE))
        jdbcTemplate.insertTestMessage(author, deletedAt = Instant.now())

        // When & Then
        listOf(author, viewer, null).forEach { assertThat(messageIdsOf(getPage(reader = it))).containsExactly(lineId) }
    }

    @Test
    @DisplayName("내가 차단한 사람의 목록과 그 사람의 글에 단 줄 댓글은 빠지고 나를 차단한 사람의 메시지는 보이며, 로그인하지 않으면 모두 온다")
    fun getUserMessages_bannedUser_omitsOnlyForViewer() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        userBanRepository.save(UserBan(user = author, bannedUser = viewer))
        val bannedMessageId = saveMessage(minute = 0, author = bannedUser)
        val messageId = saveMessage(minute = 0)
        val lineId = saveMessage(minute = 10, kind = MessageKind.LINE, postId = savePost(bannedUser, PostStatusEnum.PUBLISHED))

        // When & Then
        assertEmptyPage(getPage(bannedUser.id!!, reader = viewer))
        assertThat(messageIdsOf(getPage(reader = viewer))).containsExactly(messageId)
        assertThat(messageIdsOf(getPage(bannedUser.id!!))).containsExactly(bannedMessageId)
        assertThat(messageIdsOf(getPage())).containsExactly(lineId, messageId)
    }

    // 새 메시지일수록 id를 작게 둬 id만으로 놓은 순서를 가려내고, 섞어 저장해 저장한 순서도 가려낸다.
    @Test
    @DisplayName("올린 시각이 같은 메시지가 쪽 사이에 걸린 21개를 끝까지 읽으면 시각이 같을 때 id가 큰 것부터 한 번씩 오고, 크기를 적지 않으면 20개가 온다")
    fun getUserMessages_sameCreatedAt_returnsEveryMessageOnce() {
        // Given
        val (newerNumbers, olderNumbers) = listOf(1..11, 12..21)
        (newerNumbers + olderNumbers).sortedBy { it * 8 % 21 }.forEach {
            saveMessage(minute = if (it in newerNumbers) 10 else 0, id = messageIdOf(it))
        }
        // 통계가 없으면 PostgreSQL이 색인 순서로 읽어, 정렬에서 id를 빠뜨린 조회도 맞는 순서로 온다.
        jdbcTemplate.execute("ANALYZE messages")

        // When
        val firstPage = getPage(size = 20)
        val nextCursor = firstPage.path<String?>("data.nextCursor").orEmpty()
        val lastPage = getPage(cursor = nextCursor, size = 20)
        val smallPages =
            generateSequence(getPage(size = 5)) { page ->
                page.path<String?>("data.nextCursor")?.let { getPage(cursor = it, size = 5) }
            }.take(6).toList()

        // Then
        val messageIds = (newerNumbers.reversed() + olderNumbers.reversed()).map { messageIdOf(it) }
        assertThat(listOf(firstPage, lastPage).map { messageIdsOf(it) }).isEqualTo(messageIds.chunked(20))
        assertThat(MessageTimelineCursor.decode(nextCursor))
            .isEqualTo(MessageTimelineCursor(MessageTimelineDirection.PREVIOUS, createdAtOf(minute = 0), messageIds[19]))
        assertThat(firstPage.path<Map<String, Any?>>("data")).containsEntry("hasNext", true).containsEntry("size", 20)
        assertThat(lastPage.path<Map<String, Any?>>("data"))
            .containsEntry("hasNext", false).containsEntry("nextCursor", null).containsEntry("size", 1)
        assertThat(smallPages.map { messageIdsOf(it) }).isEqualTo(messageIds.chunked(5))
        assertThat(messageIdsOf(getPage())).isEqualTo(messageIds.take(20))
        assertThat(getPage(size = 21).path<Map<String, Any?>>("data")).containsEntry("hasNext", false).containsEntry("nextCursor", null)
    }

    @Test
    @DisplayName("로그인하면 내가 추천한 메시지만 LIKE이고, 로그인하지 않으면 모두 NONE이다")
    fun getUserMessages_likedByViewer_returnsOnlyViewerStatus() {
        // Given
        listOf(viewer to saveMessage(minute = 0), author to saveMessage(minute = 10)).forEach { (user, messageId) ->
            jdbcTemplate.update(
                """
                INSERT INTO message_like_log (id, message_id, user_id, is_liked, created_at_utc, updated_at_utc)
                VALUES (gen_random_uuid(), ?, ?, true, now(), now())
                """.trimIndent(),
                messageId,
                user.id,
            )
        }

        // When & Then
        assertThat(getPage(reader = viewer).path<List<String>>("data.content.likeStatus")).containsExactly("NONE", "LIKE")
        assertThat(getPage().path<List<String>>("data.content.likeStatus")).containsExactly("NONE", "NONE")
    }

    @Test
    @DisplayName("메시지가 1개일 때와 20개일 때 SQL 수가 같다")
    fun getUserMessages_moreMessages_keepsStatementCount() {
        // Given
        val reader = viewer

        // When
        val statementCounts =
            listOf(1 to 1, 19 to 20).map { (addedMessages, expectedMessages) ->
                repeat(addedMessages) {
                    val room = tagRepository.saveTestRoom("방-${UUID.randomUUID()}")
                    saveMessage(minute = 0, roomIds = listOf(room.id!!))
                }
                sqlStatementCounter.countStatements { assertThat(messageIdsOf(getPage(reader = reader))).hasSize(expectedMessages) }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    @Test
    @DisplayName("없는 사용자와 읽을 수 없는 커서에는 빈 쪽을, 1~100을 벗어난 크기에는 400을 받는다")
    fun getUserMessages_invalidRequest_returnsEmptyPageOrError() {
        // Given
        val messageId = saveMessage(minute = 0)

        // When & Then
        assertThat(messageIdsOf(getPage(size = 100))).containsExactly(messageId)
        assertEmptyPage(getPage(userId = UUID.randomUUID()))
        assertEmptyPage(getPage(cursor = "not-a-cursor"))
        listOf(0, 101).forEach {
            given().queryParam("size", it).get(USER_MESSAGES_PATH, author.id).then().statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        }
    }

    @Test
    @DisplayName("API 문서에 getUserMessages가 번호 없이 하나만 있다")
    fun apiDocs_getUserMessages_hasUniqueOperationId() {
        val operationIds = "paths.collectMany { it.value.values() }.operationId.findAll { it?.startsWith('getUserMessages') }"
        given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).body(operationIds, equalTo(listOf("getUserMessages")))
    }

    private fun saveMessage(
        minute: Long,
        author: User = this.author,
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
        linkId: UUID? = null,
        roomIds: List<UUID> = emptyList(),
        id: UUID? = null,
    ): UUID {
        val message = Message(kind, author.id!!, "본문", postId = postId, linkId = linkId, createdAt = createdAtOf(minute))
        message.id = id
        return messageRepository.saveRootMessage(message, roomIds).id!!
    }

    private fun savePost(
        author: User,
        status: PostStatusEnum,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = author, status = status)).id!!

    // DB가 저장하는 자릿수를 모두 채워, 커서가 시각을 줄여 담으면 이어 읽을 때 드러나게 한다.
    private fun createdAtOf(minute: Long): Instant = Instant.parse("2026-12-01T10:00:00.123456Z").plusSeconds(minute * 60)

    private fun messageIdOf(number: Int): UUID = UUID.fromString("00000000-0000-7000-8000-%012d".format(number))

    private fun getPage(
        userId: UUID = author.id!!,
        reader: User? = null,
        cursor: String? = null,
        size: Int? = null,
    ): ExtractableResponse<Response> {
        val queryParams = listOfNotNull(cursor?.let { "cursor" to it }, size?.let { "size" to it }).toMap()
        val response = jwtTokenProvider.requestAs(reader).queryParams(queryParams).get(USER_MESSAGES_PATH, userId)
        return response.then().statusCode(HttpStatus.OK.value()).extract()
    }

    private fun messageIdsOf(page: ExtractableResponse<Response>): List<UUID> =
        page.path<List<String>>("data.content.id").map { UUID.fromString(it) }

    private fun assertEmptyPage(page: ExtractableResponse<Response>) {
        assertThat(page.path<Map<String, Any?>>("data"))
            .isEqualTo(mapOf("content" to emptyList<Any>(), "nextCursor" to null, "hasNext" to false, "size" to 0))
    }
}
