package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.application.RoomMembershipService
import com.techtaurant.mainserver.room.enums.RoomStatus
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.http.Method
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItems
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("방 참여와 알림 끄기 통합 테스트")
class RoomMembershipIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var roomMembershipService: RoomMembershipService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    private lateinit var user: User
    private lateinit var room: Tag

    @BeforeEach
    fun saveUserAndRoom() {
        user = userRepository.saveTestUser()
        room = tagRepository.saveTestRoom()
    }

    @Test
    @DisplayName("같은 방에 두 번 참여해도 둘 다 성공하고 처음 참여한 기록 하나만 남는다")
    fun joinRoom_twice_keepsFirstMembership() {
        // Given
        send(Method.POST, "join").statusCode(HttpStatus.CREATED.value())
        val firstMemberships = findMemberships()

        // When
        send(Method.POST, "join").statusCode(HttpStatus.CREATED.value())

        // Then
        assertThat(firstMemberships).singleElement().extracting { it.joinedAt }.isNotNull()
        assertThat(findMemberships()).isEqualTo(firstMemberships)
    }

    @Test
    @DisplayName("같은 방에 동시에 참여해도 둘 다 성공하고 먼저 참여한 기록 하나만 남는다")
    fun joinRoom_concurrently_keepsFirstMembership() {
        // Given
        val firstMemberships = mutableListOf<Membership>()

        // When
        val otherRequest =
            TransactionTemplate(transactionManager).execute {
                // 먼저 온 참여가 아직 저장을 마치지 않은 순간에 다른 요청이 끼어들게 한다.
                roomMemberRepository.saveTestRoomMember(room, user)
                firstMemberships += findMemberships()
                CompletableFuture
                    .supplyAsync { send(Method.POST, "join").statusCode(HttpStatus.CREATED.value()) }
                    .also { awaitRequestWaitingForThisTransaction() }
            }

        // Then
        assertThat(otherRequest).succeedsWithin(10, TimeUnit.SECONDS)
        assertThat(findMemberships()).hasSize(1).isEqualTo(firstMemberships)
    }

    @Test
    @DisplayName("방에서 두 번 나가도 둘 다 성공하고, 나간 뒤에도 그 방의 알림을 끌 수 있다")
    fun muteRoom_afterLeavingTwice_mutesWithoutJoining() {
        // Given
        send(Method.POST, "join").statusCode(HttpStatus.CREATED.value())
        repeat(2) { send(Method.DELETE, "join").statusCode(HttpStatus.NO_CONTENT.value()) }

        // When
        send(Method.POST, "mute").statusCode(HttpStatus.CREATED.value())

        // Then
        assertViewerState(isJoined = false, isMuted = true)
    }

    @Test
    @DisplayName("참여한 방의 알림을 껐다가 켜면 참여 시각과 읽은 위치는 그대로이고 알림만 바뀐다")
    fun unmuteRoom_joinedAndMutedRoom_changesOnlyMute() {
        // Given
        send(Method.POST, "join").statusCode(HttpStatus.CREATED.value())
        val joinedMemberships = findMemberships()
        send(Method.POST, "mute").statusCode(HttpStatus.CREATED.value())
        assertViewerState(isJoined = true, isMuted = true)

        // When
        send(Method.DELETE, "mute").statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertViewerState(isJoined = true, isMuted = false)
        assertThat(findMemberships()).isEqualTo(joinedMemberships)
    }

    @Test
    @DisplayName("참여한 적 없는 방의 알림을 두 번씩 끄고 켜도 결과가 같고 방에 참여하지 않는다")
    fun muteAndUnmuteRoom_neverJoinedTwice_keepsSameStateWithoutJoining() {
        repeat(2) {
            send(Method.POST, "mute").statusCode(HttpStatus.CREATED.value())
            assertViewerState(isJoined = false, isMuted = true)
        }
        repeat(2) {
            send(Method.DELETE, "mute").statusCode(HttpStatus.NO_CONTENT.value())
            assertViewerState(isJoined = false, isMuted = false)
        }
    }

    @Test
    @DisplayName("한 방에서 나가고 알림을 켜도 내 다른 방과 그 방의 다른 사람은 그대로다")
    fun leaveAndUnmuteRoom_otherMembershipsExist_changesOnlyMineInThatRoom() {
        // Given
        val otherRoomId = requireNotNull(tagRepository.saveTestRoom("다른 방").id)
        val otherUser = userRepository.saveTestUser()
        listOf("join", "mute").forEach { action ->
            send(Method.POST, action).statusCode(HttpStatus.CREATED.value())
            send(Method.POST, action, roomId = otherRoomId).statusCode(HttpStatus.CREATED.value())
            send(Method.POST, action, requester = otherUser).statusCode(HttpStatus.CREATED.value())
        }

        // When
        listOf("join", "mute").forEach { send(Method.DELETE, it).statusCode(HttpStatus.NO_CONTENT.value()) }

        // Then
        assertViewerState(isJoined = false, isMuted = false)
        assertViewerState(isJoined = true, isMuted = true, roomId = otherRoomId)
        assertViewerState(isJoined = true, isMuted = true, requester = otherUser)
    }

    @ParameterizedTest
    @ValueSource(strings = ["join", "mute"])
    @DisplayName("참여한 적 없는 방에서 나가거나 알림을 켜도 성공하고 아무 기록도 생기지 않는다")
    fun leaveOrUnmuteRoom_neverJoined_succeedsWithoutMembership(action: String) {
        // When
        send(Method.DELETE, action).statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(findMemberships()).isEmpty()
    }

    @Test
    @DisplayName("알림을 끄고 나갔다가 다시 참여하면 알림은 꺼진 그대로이고 다시 참여한 때부터 읽은 것으로 본다")
    fun joinRoom_afterMutingAndLeaving_keepsMutedAndResetsLastReadAt() {
        // Given
        send(Method.POST, "join").statusCode(HttpStatus.CREATED.value())
        send(Method.POST, "mute").statusCode(HttpStatus.CREATED.value())
        val firstMembership = findMemberships().single()
        send(Method.DELETE, "join").statusCode(HttpStatus.NO_CONTENT.value())

        // When
        send(Method.POST, "join").statusCode(HttpStatus.CREATED.value())

        // Then
        assertViewerState(isJoined = true, isMuted = true)
        val rejoinedMembership = findMemberships().single()
        assertThat(rejoinedMembership.joinedAt).isAfter(firstMembership.joinedAt)
        assertThat(rejoinedMembership.lastReadAt).isEqualTo(rejoinedMembership.joinedAt)
    }

    @Test
    @DisplayName("참여한 사람이 방에서 나가면 방 상세의 참여자 수가 1 줄어든다")
    fun leaveRoom_joinedMember_decreasesMemberCount() {
        // Given
        listOf(user, userRepository.saveTestUser()).forEach { roomMemberRepository.saveTestRoomMember(room, it) }
        assertMemberCount(2)

        // When
        send(Method.DELETE, "join").statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertMemberCount(1)
    }

    @Test
    @DisplayName("방을 연 사람이 나가면 그 방에 아무도 없어도 자동으로 다시 참여하지 않는다")
    fun joinRoomsWithoutMembers_openerLeft_doesNotRejoin() {
        // Given
        roomMembershipService.joinRoomsWithoutMembers(user.id!!, listOf(room.id!!))
        assertMemberCount(1)
        send(Method.DELETE, "join").statusCode(HttpStatus.NO_CONTENT.value())

        // When
        roomMembershipService.joinRoomsWithoutMembers(user.id!!, listOf(room.id!!))

        // Then
        assertMemberCount(0)
    }

    @ParameterizedTest
    @CsvSource("POST, join", "DELETE, join", "POST, mute", "DELETE, mute")
    @DisplayName("없는 방에 참여하거나 나가거나 알림을 끄고 켜면 방을 찾을 수 없다는 404를 받는다")
    fun changeMembership_unknownRoom_returnsRoomNotFound(
        method: Method,
        action: String,
    ) {
        send(method, action, roomId = UUID.randomUUID())
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(RoomStatus.ROOM_NOT_FOUND.getCustomStatusCode()))
    }

    @ParameterizedTest
    @CsvSource("POST, join", "DELETE, join", "POST, mute", "DELETE, mute")
    @DisplayName("로그인하지 않고 참여하거나 나가거나 알림을 끄고 켜면 401을 받는다")
    fun changeMembership_anonymous_returnsUnauthorized(
        method: Method,
        action: String,
    ) {
        send(method, action, requester = null)
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
    }

    @ParameterizedTest
    @ValueSource(strings = ["join", "mute"])
    @DisplayName("탈퇴한 사용자의 토큰으로 참여하거나 알림을 끄면 사용자를 찾을 수 없다는 404를 받는다")
    fun changeMembership_withdrawnUser_returnsUserNotFound(action: String) {
        // Given
        userRepository.delete(user)

        // When & Then
        send(Method.POST, action)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(UserStatus.USER_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("참여 API 문서의 404 예시에 방과 사용자를 찾을 수 없다는 오류가 있다")
    fun apiDocs_joinRoom_documentsNotFoundErrors() {
        given()
            .get("/v3/api-docs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .rootPath("paths.'/api/rooms/{roomId}/join'.post.responses.'404'.content.'application/json'")
            .body(
                "examples.collect { it.value.value.status }",
                hasItems(RoomStatus.ROOM_NOT_FOUND.getCustomStatusCode(), UserStatus.USER_NOT_FOUND.getCustomStatusCode()),
            )
    }

    private fun send(
        method: Method,
        action: String,
        roomId: UUID = requireNotNull(room.id),
        requester: User? = user,
    ): ValidatableResponse = jwtTokenProvider.requestAs(requester).request(method, "/api/rooms/{roomId}/$action", roomId).then()

    private fun assertViewerState(
        isJoined: Boolean,
        isMuted: Boolean,
        roomId: UUID = requireNotNull(room.id),
        requester: User = user,
    ) {
        jwtTokenProvider.requestAs(requester)
            .queryParam("roomIds", roomId)
            .get("/api/rooms/me/states")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data", contains(mapOf("roomId" to roomId.toString(), "isJoined" to isJoined, "isMuted" to isMuted)))
    }

    private fun assertMemberCount(memberCount: Int) {
        given().get("/open-api/rooms/{roomId}", room.id).then().body("data.memberCount", equalTo(memberCount))
    }

    private fun awaitRequestWaitingForThisTransaction() {
        await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until {
            jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid)))",
                Boolean::class.java,
            )
        }
    }

    // DB가 저장한 시각끼리 비교해, 나노초까지 있는 Instant.now()와 어긋나지 않게 한다.
    private fun findMemberships(): List<Membership> =
        jdbcTemplate.query("SELECT joined_at_utc, last_read_at_utc FROM room_members") { row, _ ->
            Membership(row.getTimestamp("joined_at_utc")?.toInstant(), row.getTimestamp("last_read_at_utc").toInstant())
        }

    private data class Membership(val joinedAt: Instant?, val lastReadAt: Instant)
}
