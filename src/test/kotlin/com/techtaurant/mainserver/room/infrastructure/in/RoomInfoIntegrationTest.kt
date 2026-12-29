package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.entity.UserLink
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.link.infrastructure.out.UserLinkRepository
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.organization.userSummaryBodyOf
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Instant
import java.util.UUID

private const val ROOM_NOT_FOUND_STATUS = 12001

@DisplayName("방 정보 조회 통합 테스트")
class RoomInfoIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var userLinkRepository: UserLinkRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val room by lazy { tagRepository.saveTestRoom("Kotlin") }
    private val otherRoom by lazy { tagRepository.saveTestRoom("Kotlin 멀티플랫폼") }
    private val viewer by lazy { userRepository.saveTestUser("보는 사람") }
    private val author by lazy { userRepository.saveTestUser("글쓴이") }

    @Test
    @DisplayName("글 수는 발행한 글에 내 비공개 글만 더한 수이고, 누가 보아도 글 목록의 줄 수와 같다")
    fun getRoomInfo_privatePostsAndDrafts_countsPostsVisibleToViewer() {
        // Given
        repeat(4) { savePost(author) }
        savePost(author, PostStatusEnum.PRIVATE)
        savePost(author, PostStatusEnum.DRAFT)
        savePost(viewer, PostStatusEnum.PRIVATE)
        savePost(viewer, PostStatusEnum.DRAFT)
        savePost(author, room = otherRoom)

        // When & Then
        assertPostCountEqualsPostList(viewer, expectedCount = 5)
        assertPostCountEqualsPostList(userRepository.saveTestUser(), expectedCount = 4)
        assertPostCountEqualsPostList(requester = null, expectedCount = 4)
    }

    @Test
    @DisplayName("내가 차단한 사람의 글은 나에게만 세지 않고, 나를 차단한 사람의 글은 센다")
    fun getRoomInfo_bannedAuthorsPost_isNotCountedForViewer() {
        // Given
        val bannedUser = saveBannedUser()
        userBanRepository.save(UserBan(user = author, bannedUser = viewer))
        savePost(author)
        repeat(2) { savePost(bannedUser) }

        // When & Then
        assertPostCountEqualsPostList(viewer, expectedCount = 1)
        assertPostCountEqualsPostList(requester = null, expectedCount = 3)
    }

    @Test
    @DisplayName("링크 수는 이 방의 태그가 붙은 링크만 센 수이고 링크 목록의 줄 수와 같다")
    fun getRoomInfo_linksInTwoRooms_countsLinksOfRoom() {
        // Given
        saveLink(room)
        saveLink(room, otherRoom)
        saveLink(otherRoom)

        // When & Then
        getRoomInfo().body("data.linkCount", equalTo(2))
        given().get("/open-api/links?tag={tag}&size=100", room.name).then().body("data.content", hasSize<Any>(2))
    }

    @Test
    @DisplayName("여러 번 이야기한 사람도 마지막에 이야기한 시각으로 한 번만 나오고, 오래된 대화에 방금 답글을 단 사람이 맨 앞이다")
    fun getRoomInfo_repeatedSpeakersAndNewReply_ordersByLastMessage() {
        // Given
        val (oftenSpeaker, onceSpeaker, replyAuthor, nestedReplyAuthor) =
            listOf("세 번 말한 사람", "한 번 말한 사람", "답글을 단 사람", "답글의 답글을 단 사람").map { userRepository.saveTestUser(it) }
        val oldMessageId = saveMessage(oftenSpeaker, minute = 1)
        saveMessage(oftenSpeaker, minute = 2)
        saveMessage(onceSpeaker, minute = 3)
        saveMessage(oftenSpeaker, minute = 4)
        val replyId = saveMessage(replyAuthor, minute = 5, rootMessageId = oldMessageId)
        saveMessage(nestedReplyAuthor, minute = 6, rootMessageId = oldMessageId, parentMessageId = replyId)
        saveMessage(author, minute = 7, room = otherRoom)
        roomMemberRepository.saveTestRoomMember(room, userRepository.saveTestUser("참여만 한 사람"))

        // When & Then
        assertThat(findRecentParticipantNames(viewer))
            .containsExactly("답글의 답글을 단 사람", "답글을 단 사람", "세 번 말한 사람", "한 번 말한 사람")
    }

    @Test
    @DisplayName("메시지를 모두 지운 사람, 공개하지 않은 글의 대화, 지운 메시지의 답글은 모두에게, 차단한 사람과 그 대화의 답글은 나에게 나오지 않는다")
    fun getRoomInfo_hiddenMessages_excludesTheirAuthors() {
        // Given
        val bannedUser = saveBannedUser()
        val messageId = saveMessage(userRepository.saveTestUser("보통 메시지"), minute = 1)
        saveMessage(userRepository.saveTestUser("공개 글의 줄 댓글"), minute = 2, postId = savePost(author))
        val partlyDeletedSpeaker = userRepository.saveTestUser("마지막 메시지만 지운 사람")
        saveMessage(partlyDeletedSpeaker, minute = 3)
        saveMessage(partlyDeletedSpeaker, minute = 20, deletedAt = Instant.now())

        val deletedSpeaker = userRepository.saveTestUser("모두 지운 사람")
        val deletedMessageId = saveMessage(deletedSpeaker, minute = 4, deletedAt = Instant.now())
        saveMessage(deletedSpeaker, minute = 5, rootMessageId = messageId, deletedAt = Instant.now())
        saveMessage(userRepository.saveTestUser("지운 메시지의 답글"), minute = 6, rootMessageId = deletedMessageId)
        val privatePostMessageId = saveMessage(viewer, minute = 7, postId = savePost(viewer, PostStatusEnum.PRIVATE))
        saveMessage(userRepository.saveTestUser("비공개 글의 답글"), minute = 8, rootMessageId = privatePostMessageId)

        val bannedMessageId = saveMessage(bannedUser, minute = 9)
        saveMessage(bannedUser, minute = 10, rootMessageId = messageId)
        saveMessage(userRepository.saveTestUser("차단한 사람의 메시지에 단 답글"), minute = 11, rootMessageId = bannedMessageId)
        saveMessage(userRepository.saveTestUser("차단한 사람의 글에 단 줄 댓글"), minute = 12, postId = savePost(bannedUser))

        // When & Then
        val visibleToEveryone = arrayOf("마지막 메시지만 지운 사람", "공개 글의 줄 댓글", "보통 메시지")
        assertThat(findRecentParticipantNames(viewer)).containsExactly(*visibleToEveryone)
        assertThat(findRecentParticipantNames(requester = null))
            .containsExactly("차단한 사람의 글에 단 줄 댓글", "차단한 사람의 메시지에 단 답글", "차단한 사람", *visibleToEveryone)
    }

    @Test
    @DisplayName("31명이 이야기하면 가장 먼저 이야기한 사람을 뺀 30명이 나오고, 마지막 시각이 같으면 id 순서다")
    fun getRoomInfo_31Speakers_returnsLatest30() {
        // Given
        val minuteBySpeakerId =
            (0..30).associate { index ->
                val speaker = userRepository.saveTestUser()
                saveMessage(speaker, minute = index / 2)
                speaker.id.toString() to index / 2
            }
        val speakerIdsInOrder = minuteBySpeakerId.keys.sortedWith(compareByDescending<String> { minuteBySpeakerId[it] }.thenBy { it })

        // When & Then
        getRoomInfo().body("data.recentParticipants.id", equalTo(speakerIdsInOrder.take(30)))
    }

    @Test
    @DisplayName("대화가 없던 방에서 이야기하면 빈 목록에 그 사람이 들어오고, 프로필 이미지가 없는 사람의 이미지는 null이다")
    fun getRoomInfo_firstMessages_addsSpeakersWithNullableImage() {
        // Given
        val imageUser = userRepository.saveTestUser(profileImageUrl = "https://example.com/hana.png")
        val noImageUser = userRepository.saveTestUser(profileImageUrl = "")
        getRoomInfo().body("data", equalTo(mapOf("linkCount" to 0, "postCount" to 0, "recentParticipants" to emptyList<Any>())))

        // When
        saveMessage(imageUser, minute = 1)
        saveMessage(noImageUser, minute = 2)

        // Then
        val speakers = listOf(userSummaryBodyOf(noImageUser) + ("profileImageUrl" to null), userSummaryBodyOf(imageUser))
        getRoomInfo().body("data.recentParticipants", equalTo(speakers))
    }

    @Test
    @DisplayName("최근 대화한 사람이 1명인 방과 30명인 방을 조회하는 SQL 수는 같다")
    fun getRoomInfo_moreParticipants_keepsStatementCount() {
        // Given
        saveMessage(author, minute = 1, room = otherRoom)
        repeat(30) { saveMessage(userRepository.saveTestUser(), minute = it) }

        // When
        val statementCounts =
            listOf(otherRoom to 1, room to 30).map { (room, speakerCount) ->
                sqlStatementCounter.countStatements {
                    getRoomInfo(
                        room,
                        author,
                    ).body("data.recentParticipants", hasSize<Any>(speakerCount))
                }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    @Test
    @DisplayName("없는 방의 정보를 조회하면 방을 찾을 수 없다는 404를 받고, API 문서의 404 예시에도 이 오류가 있다")
    fun getRoomInfo_unknownRoom_returnsDocumentedRoomNotFound() {
        given().get("/open-api/rooms/{roomId}/info", UUID.randomUUID())
            .then()
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(ROOM_NOT_FOUND_STATUS))
        val notFoundExamples = "paths.'/open-api/rooms/{roomId}/info'.get.responses.'404'.content.'application/json'.examples"
        given().get("/v3/api-docs").then().body("$notFoundExamples.collect { it.value.value.status }", hasItem(ROOM_NOT_FOUND_STATUS))
    }

    private fun assertPostCountEqualsPostList(
        requester: User?,
        expectedCount: Int,
    ) {
        getRoomInfo(requester = requester).body("data.postCount", equalTo(expectedCount))
        val postList = jwtTokenProvider.requestAs(requester).get("/open-api/posts?tagIds={tagId}&size=100", room.id).then()
        postList.body("data.content", hasSize<Any>(expectedCount))
    }

    private fun findRecentParticipantNames(requester: User?): List<String> =
        getRoomInfo(requester = requester).extract().path("data.recentParticipants.name")

    private fun getRoomInfo(
        room: Tag = this.room,
        requester: User? = viewer,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester).get("/open-api/rooms/{roomId}/info", room.id).then().statusCode(HttpStatus.OK.value())

    private fun saveBannedUser(): User =
        userRepository.saveTestUser("차단한 사람").also { userBanRepository.save(UserBan(user = viewer, bannedUser = it)) }

    private fun savePost(
        author: User,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
        room: Tag = this.room,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = author, tags = mutableSetOf(room), status = status)).id!!

    private fun saveLink(vararg rooms: Tag) {
        val url = "https://example.com/${UUID.randomUUID()}"
        val link = linkRepository.save(Link(title = "링크", url = url, summary = "요약", tags = mutableSetOf(*rooms)))
        userLinkRepository.save(UserLink(user = author, link = link))
    }

    // 맨 위 메시지를 정하면 답글이 되고, 글을 정하면 그 글의 줄 댓글이 된다.
    private fun saveMessage(
        author: User,
        minute: Int,
        room: Tag = this.room,
        rootMessageId: UUID? = null,
        parentMessageId: UUID? = rootMessageId,
        postId: UUID? = null,
        deletedAt: Instant? = null,
    ): UUID {
        val message =
            Message(
                kind =
                    when {
                        rootMessageId != null -> MessageKind.REPLY
                        postId != null -> MessageKind.LINE
                        else -> MessageKind.MESSAGE
                    },
                authorId = author.id!!,
                content = "본문",
                parentMessageId = parentMessageId,
                rootMessageId = rootMessageId,
                postId = postId,
                deletedAt = deletedAt,
                createdAt = Instant.parse("2026-01-01T10:00:00Z").plusSeconds(minute * 60L),
            )
        return messageRepository.saveRootMessage(message, listOfNotNull(room.id.takeIf { rootMessageId == null })).id!!
    }
}
