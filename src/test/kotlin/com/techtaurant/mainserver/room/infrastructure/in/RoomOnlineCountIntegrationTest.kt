package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.TestEventStream
import com.techtaurant.mainserver.realtime.application.RealtimeHeartbeatScheduler
import com.techtaurant.mainserver.realtime.application.RoomOnlineCounter
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ExtractableResponse
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Instant
import java.util.UUID

@DisplayName("방의 지금 대화 중인 사람 수 조회 통합 테스트")
class RoomOnlineCountIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var testUserRepository: UserRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var heartbeatScheduler: RealtimeHeartbeatScheduler

    @Autowired
    private lateinit var roomOnlineCounter: RoomOnlineCounter

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val otherUser by lazy { testUserRepository.saveTestUser() }

    @Test
    @DisplayName("두 사람이 같은 방을 열면 방 목록과 방 상세의 onlineCount가 2다")
    fun getRooms_twoUsersViewingRoom_returnsTwo() {
        // Given
        val room = saveListedRoom("Kotlin")

        // When
        listOf(user, otherUser).forEach { openRoom(room, viewer = it) }

        // Then
        assertThat(findOnlineCountsInRoomList()).containsEntry(room.name, 2)
        assertThat(findOnlineCountInRoom(room)).isEqualTo(2)
    }

    @Test
    @DisplayName("한 사람이 탭 두 개로 같은 방을 열면 onlineCount가 1이다")
    fun getRooms_twoTabsOfOneUser_returnsOne() {
        // Given
        val room = saveListedRoom("Kotlin")

        // When
        repeat(2) { openRoom(room) }

        // Then
        assertThat(findOnlineCountsInRoomList()).containsEntry(room.name, 1)
        assertThat(findOnlineCountInRoom(room)).isEqualTo(1)
    }

    @Test
    @DisplayName("같은 connectionId로 다른 방에 옮기면 앞 방은 바로 0, 새 방은 1이다")
    fun getRooms_sameConnectionMovedToAnotherRoom_movesCount() {
        // Given
        val previousRoom = saveListedRoom("Kotlin")
        val nextRoom = saveListedRoom("Spring")
        val connectionId = UUID.randomUUID()
        openRoom(previousRoom, connectionId = connectionId)

        // When
        openRoom(nextRoom, connectionId = connectionId)

        // Then
        assertThat(findOnlineCountsInRoomList()).containsEntry(previousRoom.name, 0).containsEntry(nextRoom.name, 1)
    }

    @Test
    @DisplayName("로그인하지 않고 방 목록을 조회해도 방마다 onlineCount를 받고, 아무도 열지 않은 방은 0이다")
    fun getRooms_anonymous_returnsOnlineCountOfEveryRoom() {
        // Given
        val viewedRoom = saveListedRoom("Kotlin")
        val emptyRoom = saveListedRoom("Spring")
        openRoom(viewedRoom)

        // When
        val onlineCountByRoomName = findOnlineCountsInRoomList()

        // Then
        assertThat(onlineCountByRoomName).containsExactlyInAnyOrderEntriesOf(mapOf(viewedRoom.name to 1, emptyRoom.name to 0))
    }

    @Test
    @DisplayName("방을 보던 연결이 끊긴 것을 알아챈 직후에는 계속 세고, 31초 뒤의 수에서는 빠진다")
    fun getRoom_viewerDisconnected_countsOnlyDuringGracePeriod() {
        // Given
        val room = saveListedRoom("Kotlin")
        val roomId = requireNotNull(room.id)
        val stream = openRoom(room)
        stream.close()

        // When
        await().until {
            heartbeatScheduler.sendHeartbeats()
            connectionRegistry.countOpenConnections() == 0
        }

        // Then
        assertThat(findOnlineCountInRoom(room)).isEqualTo(1)
        await().untilAsserted {
            val countByRoomId = roomOnlineCounter.countOnlineUsersByRoomIds(listOf(roomId), Instant.now().plusSeconds(31))
            assertThat(countByRoomId).containsEntry(roomId, 0)
        }
    }

    @Test
    @DisplayName("접속한 사람이 있을 때와 없을 때 방 목록을 조회하는 SQL 수가 같다")
    fun getRooms_withViewers_keepsSqlStatementCount() {
        // Given
        val rooms = listOf("Kotlin", "Spring", "PostgreSQL").map { saveListedRoom(it) }
        val statementCountWithoutViewers = sqlStatementCounter.countStatements { getRooms() }

        // When
        rooms.forEach { openRoom(it, viewer = testUserRepository.saveTestUser()) }
        val statementCountWithViewers = sqlStatementCounter.countStatements { getRooms() }

        // Then
        assertThat(statementCountWithViewers).isPositive().isEqualTo(statementCountWithoutViewers)
    }

    // 참여자는 방을 여는 사람과 다른 사용자라서, 세는 사람은 모두 참여하지 않은 사람이다.
    private fun saveListedRoom(name: String): Tag =
        tagRepository.saveTestRoom(name).also { roomMemberRepository.saveTestRoomMember(it, testUserRepository.saveTestUser()) }

    private fun openRoom(
        room: Tag,
        viewer: User = user,
        connectionId: UUID = UUID.randomUUID(),
    ): TestEventStream = openConnected(connectionId, viewer, screen = "roomId" to requireNotNull(room.id))

    private fun getRooms(): ExtractableResponse<Response> =
        given().get("/open-api/rooms").then().statusCode(HttpStatus.OK.value()).extract()

    private fun findOnlineCountsInRoomList(): Map<String, Any?> =
        getRooms().path<List<Map<String, Any>>>("data.content").associate { it.getValue("name") as String to it["onlineCount"] }

    private fun findOnlineCountInRoom(room: Tag): Int? =
        given().get("/open-api/rooms/{roomId}", room.id)
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .path("data.onlineCount")
}
