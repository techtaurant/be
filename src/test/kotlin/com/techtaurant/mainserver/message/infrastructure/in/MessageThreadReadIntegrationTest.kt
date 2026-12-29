package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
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
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

@DisplayName("답글 묶음 하나 조회 통합 테스트")
class MessageThreadReadIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val author by lazy { userRepository.saveTestUser() }
    private val bannedUser by lazy { userRepository.saveTestUser() }
    private val viewer by lazy {
        userRepository.saveTestUser().also {
            userBanRepository.save(
                UserBan(user = it, bannedUser = bannedUser),
            )
        }
    }

    @Test
    @DisplayName("로그인하지 않은 사람도, 차단한 사람이 있는 사람도 방 대화와 같은 묶음을 받고, 넷째 답글을 펼치면 그 답글까지 들어 있다")
    fun getMessageThread_anonymousOrViewer_returnsSameThreadAsRoomTimeline() {
        // Given
        val room = tagRepository.saveTestRoom()
        val messageId = messageRepository.saveTestRoomMessage(listOf(room), author, "본문", Instant.now())
        val replyIds = listOf(bannedUser, author, author, author).map { jdbcTemplate.insertTestMessage(it, parentMessageId = messageId) }

        listOf(null, viewer).forEach { reader ->
            // When
            val timeline = "/open-api/rooms/${room.id}/messages"
            val thread = getData("/open-api/messages/$messageId/thread", reader)
            val revealedThread = getData("/open-api/messages/$messageId/thread?revealedReplyId=${replyIds.last()}", reader)

            // Then
            assertThat(thread).isEqualTo(getData(timeline, reader, "data.content[0].thread"))
            assertThat(revealedThread).isEqualTo(getData("$timeline?aroundMessageId=${replyIds.last()}", reader, "data.content[0].thread"))
            assertThat(revealedThread["replies"] as List<*>).extracting("id").isEqualTo(replyIds.map { it.toString() })
        }
    }

    @Test
    @DisplayName("지운 메시지는 410이고, 없는 메시지, 답글, 내가 차단한 사람의 메시지, 남의 비공개 글의 대화는 404다")
    fun getMessageThread_deletedOrNotAccessible_returnsGoneOrNotFound() {
        // Given
        val deletedMessageId = jdbcTemplate.insertTestMessage(author, deletedAt = Instant.now())
        val replyId = jdbcTemplate.insertTestMessage(author, parentMessageId = jdbcTemplate.insertTestMessage(author))
        val bannedUserMessageId = jdbcTemplate.insertTestMessage(bannedUser)
        val privatePost = postRepository.save(Post(title = "글", content = "내용", author = author, status = PostStatusEnum.PRIVATE))
        val privatePostMessageId =
            messageRepository.saveTestRoomMessage(emptyList(), author, "본문", Instant.now(), MessageKind.POST, privatePost.id)

        // When & Then
        assertThat(getErrorStatuses(deletedMessageId)).isEqualTo(410 to 11002)
        listOf(UUID.randomUUID(), replyId, bannedUserMessageId, privatePostMessageId).forEach {
            assertThat(getErrorStatuses(it)).isEqualTo(404 to 11001)
        }
    }

    @Test
    @DisplayName("답글이 2개인 두 단 대화와 15개인 여섯 단 대화의 묶음을 만드는 SQL 수가 같고, 마지막 답글까지 펼쳐도 같다")
    fun getMessageThread_moreAndDeeperReplies_keepsStatementCount() {
        // Given
        val reader = viewer
        val smallThreadUrls = saveConversation(directReplyCount = 1, depth = 2)
        val largeThreadUrls = saveConversation(directReplyCount = 10, depth = 6)
        val replyCountByUrl = (smallThreadUrls + largeThreadUrls).zip(listOf(2, 2, 4, 15))

        // When
        val statementCounts =
            replyCountByUrl.map { (url, replyCount) ->
                sqlStatementCounter.countStatements {
                    assertThat(getData(url, reader)["replies"] as List<*>).hasSize(replyCount)
                }
            }

        // Then
        assertThat(statementCounts.first()).isPositive()
        assertThat(statementCounts).containsOnly(statementCounts.first())
    }

    // 첫 답글 아래로만 깊어지는 대화를 만들고, 그대로 읽는 주소와 마지막 답글까지 펼치는 주소를 준다.
    private fun saveConversation(
        directReplyCount: Int,
        depth: Int,
    ): List<String> {
        val messageId = jdbcTemplate.insertTestMessage(author)
        val directReplyIds = List(directReplyCount) { jdbcTemplate.insertTestMessage(author, parentMessageId = messageId) }
        val deepestReplyId =
            (2..depth).fold(directReplyIds.first()) { parentReplyId, _ ->
                jdbcTemplate.insertTestMessage(author, parentMessageId = parentReplyId, rootMessageId = messageId)
            }
        val lastReplyId = if (directReplyCount == 1) deepestReplyId else directReplyIds.last()
        val url = "/open-api/messages/$messageId/thread"
        return listOf(url, "$url?revealedReplyId=$lastReplyId")
    }

    private fun getData(
        url: String,
        reader: User?,
        jsonPath: String = "data",
    ): Map<String, Any?> = jwtTokenProvider.requestAs(reader).get(url).then().statusCode(200).extract().path(jsonPath)

    private fun getErrorStatuses(messageId: UUID): Pair<Int, Int> {
        val response = jwtTokenProvider.requestAs(viewer).get("/open-api/messages/$messageId/thread")
        return response.statusCode to response.jsonPath().getInt("status")
    }
}
