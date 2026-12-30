package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.saveTestRoomMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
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
import java.time.ZoneOffset
import java.util.UUID

private const val MY_REPOSTS_PATH = "/api/users/me/reposts"

@DisplayName("내가 리포스트한 메시지 목록 통합 테스트")
class UserRepostIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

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

    private val reader by lazy { userRepository.saveTestUser() }
    private val author by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("쓴 순서와 반대로 리포스트하면 나중에 리포스트한 것부터 한 건 조회와 같은 모양으로 온다")
    fun getMyReposts_repostedInReverseOrder_returnsLatestRepostFirst() {
        // Given
        val messageIds = (1L..3L).map { saveMessage(minute = it) }
        messageIds.reversed().forEach { repost(it) }

        // When
        val page = getPage()

        // Then
        assertThat(messageIdsOf(page)).isEqualTo(messageIds)
        assertThat(page.path<List<Map<String, Any?>>>("data.content")).isEqualTo(messageIds.map { getMessage(it) })
        assertThat(page.path<List<Boolean>>("data.content.isReposted")).containsExactly(true, true, true)
        assertThat(page.path<Map<String, Any?>>("data"))
            .containsEntry("hasNext", false).containsEntry("nextCursor", null).containsEntry("size", 3)
    }

    @Test
    @DisplayName("처음 리포스트한 것을 취소하고 다시 리포스트하면 맨 앞에 온다")
    fun getMyReposts_repostedAgain_returnsItFirst() {
        // Given
        val (firstId, secondId, thirdId) = (1L..3L).map { saveMessage(minute = it) }
        listOf(firstId, secondId, thirdId).forEach { repost(it) }
        cancelRepost(firstId)
        repost(firstId)

        // When
        val page = getPage()

        // Then
        assertThat(messageIdsOf(page)).containsExactly(firstId, thirdId, secondId)
    }

    // 빠지는 것을 더 나중에 리포스트해, 한 쪽을 자른 뒤에 거르는 조회는 빈 쪽이 오게 한다.
    @Test
    @DisplayName("리포스트한 뒤 지운 메시지, 차단한 사람의 메시지, 비공개로 바꾼 내 글의 대표 메시지는 오지 않는다")
    fun getMyReposts_hiddenAfterRepost_omitsThem() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        val post = Post(title = "글", content = "본문", author = reader, status = PostStatusEnum.PUBLISHED)
        val postId = postRepository.save(post).id!!
        val visibleMessageId = saveMessage(minute = 1)
        val deletedMessageId = saveMessage(minute = 2)
        val bannedMessageId = saveMessage(minute = 3, author = bannedUser)
        val postMessageId = saveMessage(minute = 4, author = reader, kind = MessageKind.POST, postId = postId)
        listOf(visibleMessageId, deletedMessageId, bannedMessageId, postMessageId).forEach { repost(it) }
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", deletedMessageId)
        userBanRepository.save(UserBan(user = reader, bannedUser = bannedUser))
        jdbcTemplate.update("UPDATE posts SET status = 'PRIVATE' WHERE id = ?", postId)

        // When
        val page = getPage(size = 1)

        // Then
        assertThat(messageIdsOf(page)).containsExactly(visibleMessageId)
        assertThat(page.path<Map<String, Any?>>("data"))
            .containsEntry("hasNext", false).containsEntry("nextCursor", null).containsEntry("size", 1)
    }

    @Test
    @DisplayName("다른 사람이 리포스트한 메시지는 오지 않고 내가 리포스트한 것만 온다")
    fun getMyReposts_otherUserReposted_returnsOnlyMine() {
        // Given
        val myRepostId = saveMessage(minute = 1)
        val otherRepostId = saveMessage(minute = 2)
        repost(myRepostId)
        repost(otherRepostId, user = author)

        // When
        val page = getPage()

        // Then
        assertThat(messageIdsOf(page)).containsExactly(myRepostId)
    }

    @Test
    @DisplayName("로그인하지 않고 부르면 401을 받는다")
    fun getMyReposts_anonymous_returnsUnauthorized() {
        // When & Then
        jwtTokenProvider.requestAs(null).get(MY_REPOSTS_PATH).then()
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
    }

    // 나중에 리포스트한 것일수록 id를 작게 두고 섞어 넣어, id나 쓴 시각이나 저장한 순서로만 놓은 목록을 가려낸다.
    @Test
    @DisplayName("리포스트한 시각이 같은 것이 쪽 사이에 걸린 21개를 20개씩 끝까지 읽으면 시각이 같을 때 id가 큰 것부터 한 번씩 온다")
    fun getMyReposts_sameRepostedAt_returnsEveryMessageOnce() {
        // Given
        val (newerNumbers, olderNumbers) = listOf(1..11, 12..21)
        (newerNumbers + olderNumbers).sortedBy { it * 8 % 21 }.forEach {
            val messageId = saveMessage(minute = it.toLong(), id = messageIdOf(it))
            insertRepost(messageId, repostedAt = timeOf(minute = if (it in newerNumbers) 40 else 30))
        }
        // 통계가 없으면 PostgreSQL이 색인 순서로 읽어, 정렬에서 id를 빠뜨린 조회도 맞는 순서로 온다.
        jdbcTemplate.execute("ANALYZE messages")
        jdbcTemplate.execute("ANALYZE message_reposts")

        // When
        val firstPage = getPage(size = 20)
        val lastPage = getPage(cursor = firstPage.path<String?>("data.nextCursor").orEmpty(), size = 20)

        // Then
        val messageIds = (newerNumbers.reversed() + olderNumbers.reversed()).map { messageIdOf(it) }
        assertThat(listOf(firstPage, lastPage).map { messageIdsOf(it) }).isEqualTo(messageIds.chunked(20))
        assertThat(firstPage.path<Map<String, Any?>>("data")).containsEntry("hasNext", true).containsEntry("size", 20)
        assertThat(lastPage.path<Map<String, Any?>>("data"))
            .containsEntry("hasNext", false).containsEntry("nextCursor", null).containsEntry("size", 1)
    }

    @Test
    @DisplayName("리포스트가 1개일 때와 20개일 때 SQL 수가 같다")
    fun getMyReposts_moreReposts_keepsStatementCount() {
        // Given
        val rooms = listOf("Kotlin", "Linux").map { tagRepository.saveTestRoom(it) }

        // When
        val statementCounts =
            listOf(1 to 1, 19 to 20).map { (addedReposts, expectedMessages) ->
                repeat(addedReposts) {
                    repost(messageRepository.saveTestRoomMessage(rooms, userRepository.saveTestUser(), timeOf(minute = 1)))
                }
                sqlStatementCounter.countStatements { assertThat(messageIdsOf(getPage())).hasSize(expectedMessages) }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    @Test
    @DisplayName("읽을 수 없는 커서에는 빈 쪽을, 1~100을 벗어난 크기에는 400을 받는다")
    fun getMyReposts_invalidRequest_returnsEmptyPageOrError() {
        // Given
        val messageId = saveMessage(minute = 1)
        repost(messageId)

        // When & Then
        assertThat(messageIdsOf(getPage(size = 100))).containsExactly(messageId)
        assertThat(getPage(cursor = "not-a-cursor").path<Map<String, Any?>>("data"))
            .isEqualTo(mapOf("content" to emptyList<Any>(), "nextCursor" to null, "hasNext" to false, "size" to 0))
        listOf(0, 101).forEach {
            jwtTokenProvider.requestAs(reader).queryParam("size", it).get(MY_REPOSTS_PATH).then()
                .statusCode(HttpStatus.BAD_REQUEST.value())
                .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        }
    }

    private fun saveMessage(
        minute: Long,
        author: User = this.author,
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
        id: UUID? = null,
    ): UUID {
        val message = Message(kind, author.id!!, "본문", postId = postId, createdAt = timeOf(minute))
        message.id = id
        return messageRepository.saveRootMessage(message, emptyList()).id!!
    }

    private fun repost(
        messageId: UUID,
        user: User = reader,
    ) {
        jwtTokenProvider.requestAs(user).post("/api/messages/{messageId}/repost", messageId)
            .then().statusCode(HttpStatus.CREATED.value())
    }

    private fun cancelRepost(messageId: UUID) {
        jwtTokenProvider.requestAs(reader).delete("/api/messages/{messageId}/repost", messageId)
            .then().statusCode(HttpStatus.NO_CONTENT.value())
    }

    // 리포스트 API는 시각을 정할 수 없어 행을 직접 넣는다.
    private fun insertRepost(
        messageId: UUID,
        repostedAt: Instant,
    ) {
        jdbcTemplate.update(
            "INSERT INTO message_reposts (message_id, user_id, created_at_utc) VALUES (?, ?, ?)",
            messageId,
            reader.id,
            repostedAt.atOffset(ZoneOffset.UTC),
        )
    }

    // DB가 저장하는 자릿수를 모두 채워, 커서가 시각을 줄여 담으면 이어 읽을 때 드러나게 한다.
    private fun timeOf(minute: Long): Instant = Instant.parse("2026-12-01T10:00:00.123456Z").plusSeconds(minute * 60)

    private fun messageIdOf(number: Int): UUID = UUID.fromString("00000000-0000-7000-8000-%012d".format(number))

    private fun getPage(
        cursor: String? = null,
        size: Int? = null,
    ): ExtractableResponse<Response> {
        val queryParams = listOfNotNull(cursor?.let { "cursor" to it }, size?.let { "size" to it }).toMap()
        val response = jwtTokenProvider.requestAs(reader).queryParams(queryParams).get(MY_REPOSTS_PATH)
        return response.then().statusCode(HttpStatus.OK.value()).extract()
    }

    private fun getMessage(messageId: UUID): Map<String, Any?> =
        jwtTokenProvider.requestAs(reader).get("/open-api/messages/{messageId}", messageId)
            .then().statusCode(HttpStatus.OK.value()).extract().path("data")

    private fun messageIdsOf(page: ExtractableResponse<Response>): List<UUID> =
        page.path<List<String>>("data.content.id").map { UUID.fromString(it) }
}
