package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.base.awaitRequestWaitingForThisTransaction
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.message.saveTestRoomMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.application.RoomMembershipService
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.Method
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.everyItem
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("참여한 방 목록과 안 읽은 수 통합 테스트")
class RoomUnreadCountIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var roomMembershipService: RoomMembershipService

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
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val joinedAt = Instant.parse("2026-12-01T10:00:00Z")
    private val viewer by lazy { userRepository.saveTestUser() }
    private val author by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("참여한 뒤 다른 사람이 메시지 3개를 올리면 참여한 방 목록에 그 방의 안 읽은 수가 3으로 나온다")
    fun getMyRooms_threeNewMessages_returnsUnreadCount() {
        // Given
        val room = saveJoinedRoom("PostgreSQL")
        (1..3).forEach { saveMessage(room, minute = it) }

        // When & Then
        getMyRooms()
            .statusCode(HttpStatus.OK.value())
            .body("data", contains(mapOf("id" to room.id.toString(), "name" to "PostgreSQL", "isMuted" to false, "unreadCount" to 3)))
    }

    @Test
    @DisplayName("내가 쓴 메시지, 지운 메시지, 차단한 사람의 메시지, 공개하지 않은 글의 대화, 참여하기 전 메시지, 이미 읽은 메시지, 답글은 세지 않는다")
    fun getMyRooms_messagesNotToCount_excludesThem() {
        // Given
        val bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        saveMessage(saveJoinedRoom("보통 메시지"))
        saveMessage(saveJoinedRoom("공개한 글"), postId = savePost(author, PostStatusEnum.PUBLISHED))
        saveMessage(saveJoinedRoom("내가 쓴 메시지"), author = viewer)
        saveMessage(saveJoinedRoom("지운 메시지"), deletedAt = Instant.now())
        saveMessage(saveJoinedRoom("차단한 사람의 메시지"), author = bannedUser)
        saveMessage(saveJoinedRoom("차단한 사람의 글"), postId = savePost(bannedUser, PostStatusEnum.PUBLISHED))
        saveMessage(saveJoinedRoom("비공개로 바꾼 글"), postId = savePost(author, PostStatusEnum.PRIVATE))
        saveMessage(saveJoinedRoom("비공개로 바꾼 내 글"), postId = savePost(viewer, PostStatusEnum.PRIVATE))
        saveMessage(saveJoinedRoom("참여하기 전 메시지"), minute = -1)
        saveMessage(saveJoinedRoom("이미 읽은 메시지", lastReadAt = joinedAt.plusSeconds(60)), minute = 1)
        jdbcTemplate.insertTestMessage(author, parentMessageId = saveMessage(saveJoinedRoom("답글"), author = viewer))

        // When & Then
        assertThat(unreadCountByRoomName()).isEqualTo(
            mapOf(
                "보통 메시지" to 1,
                "공개한 글" to 1,
                "내가 쓴 메시지" to 0,
                "지운 메시지" to 0,
                "차단한 사람의 메시지" to 0,
                "차단한 사람의 글" to 0,
                "비공개로 바꾼 글" to 0,
                "비공개로 바꾼 내 글" to 0,
                "참여하기 전 메시지" to 0,
                "이미 읽은 메시지" to 0,
                "답글" to 0,
            ),
        )
    }

    @Test
    @DisplayName("알림을 끈 방은 목록에 남고 수가 0이며, 다시 켜면 센 수가 돌아오고, 나가면 목록에서 빠진다")
    fun getMyRooms_muteUnmuteAndLeave_changesCountAndList() {
        // Given
        val room = saveJoinedRoom("Kotlin")
        (1..2).forEach { saveMessage(room, minute = it) }

        // When & Then
        changeMembership(Method.POST, room, "mute")
        getMyRooms().body("data.isMuted", contains(true)).body("data.unreadCount", contains(0))
        changeMembership(Method.DELETE, room, "mute")
        getMyRooms().body("data.isMuted", contains(false)).body("data.unreadCount", contains(2))
        changeMembership(Method.DELETE, room, "join")
        assertThat(unreadCountByRoomName()).isEmpty()
    }

    // 방을 읽은 뒤 안 읽은 수를 세는 조회에서 요청을 세우고, 그 사이에 알림을 켠다.
    @Test
    @DisplayName("목록을 읽는 사이에 알림을 켜도 알림 상태와 안 읽은 수는 모두 읽기 시작한 시점의 값이다")
    fun getMyRooms_unmutedWhileReading_returnsSingleSnapshot() {
        // Given
        val room = saveJoinedRoom("Kotlin")
        saveMessage(room)
        roomMembershipService.muteRoom(viewer.id!!, room.id!!)

        // When
        val request =
            transactionTemplate.execute {
                jdbcTemplate.execute("LOCK TABLE message_rooms IN ACCESS EXCLUSIVE MODE")
                val request = CompletableFuture.supplyAsync { getMyRooms() }
                jdbcTemplate.awaitRequestWaitingForThisTransaction(request)
                roomMembershipService.unmuteRoom(viewer.id!!, room.id!!)
                request
            }!!

        // Then
        request.get(10, TimeUnit.SECONDS).body("data.isMuted", contains(true)).body("data.unreadCount", contains(0))
        getMyRooms().body("data.isMuted", contains(false)).body("data.unreadCount", contains(1))
    }

    @Test
    @DisplayName("안 읽은 메시지가 150개면 내가 쓴 메시지가 사이사이에 있어도 100이고, 다른 방의 수는 줄지 않는다")
    fun getMyRooms_150UnreadMessages_returns100() {
        // Given
        val busyRoom = saveJoinedRoom("붐비는 방")
        (1..150).forEach { minute ->
            saveMessage(busyRoom, minute = minute)
            saveMessage(busyRoom, minute = minute, author = viewer)
        }
        val quietRoom = saveJoinedRoom("한산한 방")
        (1..2).forEach { saveMessage(quietRoom, minute = it) }

        // When & Then
        assertThat(unreadCountByRoomName()).isEqualTo(mapOf("붐비는 방" to 100, "한산한 방" to 2))
    }

    @Test
    @DisplayName("내가 참여한 방만 참여한 순서로 나오고, 먼저 참여한 방에서 나갔다가 다시 참여하면 뒤로 간다")
    fun getMyRooms_rejoinFirstRoom_movesItToLast() {
        // Given
        val (firstRoom, secondRoom, otherUsersRoom) = listOf("첫 방", "둘째 방", "남의 방").map { tagRepository.saveTestRoom(it) }
        roomMemberRepository.saveTestRoomMember(otherUsersRoom, author)
        listOf(firstRoom, secondRoom).forEach { changeMembership(Method.POST, it, "join") }
        getMyRooms().body("data.name", contains("첫 방", "둘째 방"))

        // When
        listOf(Method.DELETE, Method.POST).forEach { changeMembership(it, firstRoom, "join") }

        // Then
        getMyRooms().body("data.name", contains("둘째 방", "첫 방"))
    }

    @Test
    @DisplayName("방 1개에 참여한 사람과 20개에 참여한 사람의 목록은 SQL 수가 같고, 참여한 시각이 같은 방은 id 순으로 나온다")
    fun getMyRooms_moreRooms_keepsStatementCount() {
        // Given
        val rooms = (1..20).map { tagRepository.saveTestRoom("방 $it") }
        saveMessage(*rooms.toTypedArray())
        val singleRoomUser = userRepository.saveTestUser()
        roomMemberRepository.saveTestRoomMember(rooms.first(), singleRoomUser, joinedAt)
        rooms.reversed().forEach { roomMemberRepository.saveTestRoomMember(it, viewer, joinedAt) }

        // When
        val statementCounts =
            mapOf(singleRoomUser to rooms.take(1), viewer to rooms).map { (user, joinedRooms) ->
                val roomIdsInOrder = joinedRooms.map { it.id.toString() }.sorted()
                sqlStatementCounter.countStatements {
                    getMyRooms(user).body("data.id", equalTo(roomIdsInOrder)).body("data.unreadCount", everyItem(equalTo(1)))
                }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    @Test
    @DisplayName("로그인하지 않고 참여한 방 목록을 조회하면 401을 받는다")
    fun getMyRooms_anonymous_returnsUnauthorized() {
        getMyRooms(requester = null)
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
    }

    private fun saveJoinedRoom(
        name: String,
        lastReadAt: Instant = joinedAt,
    ): Tag = tagRepository.saveTestRoom(name).also { roomMemberRepository.saveTestRoomMember(it, viewer, joinedAt, lastReadAt) }

    private fun saveMessage(
        vararg rooms: Tag,
        minute: Int = 1,
        author: User = this.author,
        postId: UUID? = null,
        deletedAt: Instant? = null,
    ): UUID {
        val createdAt = joinedAt.plusSeconds(minute * 60L)
        return messageRepository.saveTestRoomMessage(rooms.toList(), author, createdAt, postId, deletedAt)
    }

    private fun savePost(
        author: User,
        status: PostStatusEnum,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = author, status = status)).id!!

    private fun getMyRooms(requester: User? = viewer): ValidatableResponse =
        jwtTokenProvider.requestAs(requester).get("/api/users/me/rooms").then()

    private fun unreadCountByRoomName(): Map<Any?, Any?> =
        getMyRooms()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .path<List<Map<String, Any?>>>("data")
            .associate { it["name"] to it["unreadCount"] }

    private fun changeMembership(
        method: Method,
        room: Tag,
        action: String,
    ) {
        val status = if (method == Method.POST) HttpStatus.CREATED else HttpStatus.NO_CONTENT
        jwtTokenProvider.requestAs(viewer).request(method, "/api/rooms/{roomId}/$action", room.id).then().statusCode(status.value())
    }
}
