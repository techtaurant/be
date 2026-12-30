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

    @Test
    @DisplayName("참여자가 적어도 지금 사람이 있는 방이 아무도 없는 방보다 먼저 나온다")
    fun getRooms_viewerInSmallerRoom_returnsViewedRoomFirst() {
        // Given
        val crowdedRoom = saveListedRoom("Kotlin", memberCount = 3)
        val viewedRoom = saveListedRoom("Spring")
        openRoomWithViewers(viewedRoom, viewerCount = 1)

        // When
        val response = getRooms()

        // Then
        assertThat(response.path<List<String>>("data.content.name")).containsExactly(viewedRoom.name, crowdedRoom.name)
        assertThat(response.path<List<Int>>("data.content.onlineCount")).containsExactly(1, 0)
    }

    @Test
    @DisplayName("사람이 있는 방과 없는 방이 섞여도 두 개씩 끝까지 이어 읽으면 빠지거나 겹치는 방이 없다")
    fun getRooms_readViewedAndEmptyRoomsToLastPage_returnsEveryRoomOnce() {
        // Given
        val mostViewedRoom = saveListedRoom("Kotlin")
        val (firstTiedRoom, secondTiedRoom) = listOf("Spring", "JPA").map { saveListedRoom(it) }.sortedBy { it.id.toString() }
        // 참여자가 많은 방의 id가 더 커야 커서가 참여자 수를 빠뜨렸을 때 방이 빠진다.
        val (quietRoom, crowdedRoom) = listOf("Redis", "Kafka").map { saveListedRoom(it) }.sortedBy { it.id.toString() }
        addMembers(crowdedRoom, count = 2)
        openRoomWithViewers(mostViewedRoom, viewerCount = 2)
        listOf(firstTiedRoom, secondTiedRoom).forEach { openRoomWithViewers(it, viewerCount = 1) }
        val roomsInOrder = listOf(mostViewedRoom, firstTiedRoom, secondTiedRoom, crowdedRoom, quietRoom)

        // When
        val pages = mutableListOf(getRooms(mapOf("size" to 2)))
        while (pages.last().path<Boolean>("data.hasNext") && pages.size < roomsInOrder.size) {
            pages += getRooms(mapOf("size" to 2, "cursor" to pages.last().path<String>("data.nextCursor")))
        }

        // Then
        val roomIdsByPage = pages.map { it.path<List<String>>("data.content.id") }
        assertThat(roomIdsByPage).isEqualTo(roomsInOrder.map { it.id.toString() }.chunked(2))
        assertThat(pages.last().path<String?>("data.nextCursor")).isNull()
    }

    @Test
    @DisplayName("이름으로 찾은 방도 지금 사람이 많은 순으로 나온다")
    fun getRooms_keywordWithViewers_returnsMostViewedFirst() {
        // Given
        val emptyRoom = saveListedRoom("Kotlin Backend", memberCount = 3)
        val viewedRoom = saveListedRoom("Kotlin Android", memberCount = 2)
        val mostViewedRoom = saveListedRoom("Kotlin Coroutine")
        val unmatchedRoom = saveListedRoom("Spring")
        openRoomWithViewers(viewedRoom, viewerCount = 1)
        openRoomWithViewers(mostViewedRoom, viewerCount = 2)
        openRoomWithViewers(unmatchedRoom, viewerCount = 1)

        // When
        val response = getRooms(mapOf("keyword" to "kotlin"))

        // Then
        assertThat(response.path<List<String>>("data.content.name"))
            .containsExactly(mostViewedRoom.name, viewedRoom.name, emptyRoom.name)
    }

    // 참여자는 방을 여는 사람과 다른 사용자라서, 세는 사람은 모두 참여하지 않은 사람이다.
    private fun saveListedRoom(
        name: String,
        memberCount: Int = 1,
    ): Tag = tagRepository.saveTestRoom(name).also { addMembers(it, memberCount) }

    private fun addMembers(
        room: Tag,
        count: Int,
    ) {
        repeat(count) { roomMemberRepository.saveTestRoomMember(room, testUserRepository.saveTestUser()) }
    }

    private fun openRoomWithViewers(
        room: Tag,
        viewerCount: Int,
    ) {
        repeat(viewerCount) { openRoom(room, viewer = testUserRepository.saveTestUser()) }
    }

    private fun openRoom(
        room: Tag,
        viewer: User = user,
        connectionId: UUID = UUID.randomUUID(),
    ): TestEventStream = openConnected(connectionId, viewer, screen = "roomId" to requireNotNull(room.id))

    private fun getRooms(queryParams: Map<String, Any> = emptyMap()): ExtractableResponse<Response> =
        given().queryParams(queryParams).get("/open-api/rooms").then().statusCode(HttpStatus.OK.value()).extract()

    private fun findOnlineCountsInRoomList(): Map<String, Any?> =
        getRooms().path<List<Map<String, Any>>>("data.content").associate { it.getValue("name") as String to it["onlineCount"] }

    private fun findOnlineCountInRoom(room: Tag): Int? =
        given().get("/open-api/rooms/{roomId}", room.id)
            .then()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .path("data.onlineCount")
}
