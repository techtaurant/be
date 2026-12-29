package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.organization.userSummaryBodyOf
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMessage
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Instant
import java.util.UUID

@DisplayName("메시지에서 글 요약을 표시하는 기준 통합 테스트")
class MessagePostSummaryDisplayIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val author by lazy { userRepository.saveTestUser() }
    private val commenter by lazy { userRepository.saveTestUser() }
    private val viewer by lazy { userRepository.saveTestUser() }
    private val otherViewer by lazy { userRepository.saveTestUser() }
    private val room by lazy { tagRepository.saveTestRoom() }

    @ParameterizedTest
    @EnumSource
    @DisplayName("글의 대표 메시지와 줄 댓글을 어디서 읽어도, 글 요약의 공동 저자는 읽는 사람의 설정에 맞게 지정된 순서로 온다")
    fun getMessages_postSummary_followsReaderSetting(readPath: ReadPath) {
        // Given
        val (first, second, third, fourth) = saveCoauthors(4)
        val coauthorsByMessageId =
            saveConversations(listOf(first, second, third), listOf(second), listOf(second, fourth), listOf(third, first))
        listOf(viewer, otherViewer).forEach { reader -> listOf(author, commenter).forEach { follow(reader, it) } }
        val summariesBeforeBans = getPostSummaries(readPath, coauthorsByMessageId.keys, viewer)
        val viewerBans = listOf(second, fourth).map { ban(viewer, it) }
        ban(otherViewer, first)
        ban(third, viewer)

        // When
        val readers = listOf(viewer, null, otherViewer, viewer).filterNot { it == null && readPath == ReadPath.FOLLOWING_FEED }
        val summariesByReader = readers.map { it to getPostSummaries(readPath, coauthorsByMessageId.keys, it) }
        viewerBans.forEach { userBanRepository.delete(it) }
        val summariesAfterUnban = getPostSummaries(readPath, coauthorsByMessageId.keys, viewer)

        // Then
        val omittedCoauthorsByReader = mapOf(viewer to listOf(second, fourth), otherViewer to listOf(first), null to emptyList())
        summariesByReader.forEach { (reader, summaries) ->
            val expectedSummaries =
                coauthorsByMessageId.mapValues { (messageId, coauthors) ->
                    val visibleCoauthors = coauthors - omittedCoauthorsByReader.getValue(reader).toSet()
                    summariesBeforeBans.getValue(messageId) + ("coauthors" to visibleCoauthors.map { userSummaryBodyOf(it) })
                }
            assertThat(summaries).isEqualTo(expectedSummaries)
        }
        assertThat(summariesAfterUnban).isEqualTo(summariesBeforeBans)
        assertThat(summariesAfterUnban.mapValues { it.value["coauthors"] })
            .isEqualTo(coauthorsByMessageId.mapValues { (_, coauthors) -> coauthors.map { userSummaryBodyOf(it) } })
    }

    @Test
    @DisplayName("글 상세의 공동 저자와 저장된 공동 저자는 읽는 사람의 설정과 관계없이 지정된 순서 그대로다")
    fun getPostDetail_readerSetting_keepsDesignatedCoauthors() {
        // Given
        val coauthors = saveCoauthors(3)
        val coauthorIds = coauthors.map { it.id!! }
        val postId = savePost(coauthors).id!!
        ban(viewer, coauthors[1])

        // When
        val detailCoauthorIds = getData<List<String>>("/open-api/posts/$postId", viewer, "data.coauthors.id")

        // Then
        assertThat(detailCoauthorIds).isEqualTo(coauthorIds.map { it.toString() })
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(postId)).isEqualTo(coauthorIds)
    }

    @Test
    @DisplayName("글과 공동 저자가 늘어도 로그인한 사람과 로그인하지 않은 사람 모두 SQL 수가 같다")
    fun getRoomMessages_morePostsAndCoauthors_keepsStatementCount() {
        // Given
        val omittedCoauthor = saveCoauthors(1).single().also { ban(viewer, it) }
        val conversationsByRoom =
            listOf(1, 10).associate { count ->
                val conversations = List(count) { saveCoauthors(count) + omittedCoauthor }
                val countedRoom = tagRepository.saveTestRoom("글 ${count}개")
                countedRoom to saveConversations(*conversations.toTypedArray(), room = countedRoom)
            }

        listOf(viewer, null).forEach { reader ->
            // When
            val statementCounts =
                conversationsByRoom.map { (countedRoom, coauthorsByMessageId) ->
                    var summaries = emptyMap<UUID, Map<String, Any?>>()
                    val statementCount =
                        sqlStatementCounter.countStatements {
                            summaries = getPostSummaries(ReadPath.ROOM, coauthorsByMessageId.keys, reader, countedRoom)
                        }
                    val omittedCount = if (reader == null) 0 else 1
                    assertThat(summaries.mapValues { (it.value["coauthors"] as List<*>).size })
                        .isEqualTo(coauthorsByMessageId.mapValues { it.value.size - omittedCount })
                    statementCount
                }

            // Then
            assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
        }
    }

    enum class ReadPath { MESSAGE, ROOM, ROOM_AROUND_MESSAGE, HOME_FEED, FOLLOWING_FEED }

    private fun getPostSummaries(
        readPath: ReadPath,
        messageIds: Collection<UUID>,
        reader: User?,
        room: Tag = this.room,
    ): Map<UUID, Map<String, Any?>> {
        val roomPath = "/open-api/rooms/${room.id}/messages"
        val messages: List<Map<String, Any?>> =
            when (readPath) {
                ReadPath.MESSAGE -> messageIds.map { getData("/open-api/messages/$it", reader, "data") }
                ReadPath.ROOM -> getData(roomPath, reader, "data.content.thread.message")
                ReadPath.ROOM_AROUND_MESSAGE ->
                    getData("$roomPath?aroundMessageId=${messageIds.last()}", reader, "data.content.thread.message")
                ReadPath.HOME_FEED -> getData("/open-api/feed/messages", reader, "data.content.message")
                ReadPath.FOLLOWING_FEED -> getData("/api/feed/following/messages", reader, "data.content.message")
            }
        @Suppress("UNCHECKED_CAST")
        return messages.associate { UUID.fromString(it["id"] as String) to it["post"] as Map<String, Any?> }
    }

    private fun <T> getData(
        url: String,
        reader: User?,
        dataPath: String,
    ): T = jwtTokenProvider.requestAs(reader).get(url).then().statusCode(HttpStatus.OK.value()).extract().path(dataPath)

    // 글마다 대표 메시지와 줄 댓글을 하나씩 올린다.
    private fun saveConversations(
        vararg coauthorsOfPosts: List<User>,
        room: Tag = this.room,
    ): Map<UUID, List<User>> =
        coauthorsOfPosts.flatMap { coauthors ->
            val postId = savePost(coauthors).id
            listOf(MessageKind.POST to author, MessageKind.LINE to commenter).map { (kind, writer) ->
                messageRepository.saveTestRoomMessage(listOf(room), writer, "본문", Instant.now(), kind, postId) to coauthors
            }
        }.toMap()

    private fun savePost(coauthors: List<User>): Post =
        postRepository.save(Post(title = "글", content = "본문", author = author)).also { post ->
            coauthors.forEach { postCoauthorRepository.saveCoauthors(post.id!!, listOf(it.id!!)) }
        }

    // 지정한 순서가 id의 순서와 다르도록 나중에 만든 사람부터 돌려준다.
    private fun saveCoauthors(count: Int): List<User> = List(count) { userRepository.saveTestUser() }.reversed()

    private fun ban(
        user: User,
        bannedUser: User,
    ): UserBan = userBanRepository.save(UserBan(user, bannedUser))

    private fun follow(
        follower: User,
        following: User,
    ) {
        userFollowRepository.save(UserFollow(follower = follower, following = following))
    }
}
