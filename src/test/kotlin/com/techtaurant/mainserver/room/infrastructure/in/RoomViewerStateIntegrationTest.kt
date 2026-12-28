package com.techtaurant.mainserver.room.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("여러 방의 내 상태 조회 통합 테스트")
class RoomViewerStateIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val viewer by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("없는 방과 되풀이한 방을 섞어 보내면 있는 방의 내 상태만 요청한 순서로 한 번씩 나온다")
    fun getRoomViewerStates_unknownAndRepeatedRooms_returnsExistingRoomsInRequestedOrder() {
        // Given
        val joinedRoom = tagRepository.saveTestRoom("참여한 방")
        val otherUsersRoom = tagRepository.saveTestRoom("다른 사람만 참여한 방")
        roomMemberRepository.saveTestRoomMember(joinedRoom, viewer)
        roomMemberRepository.saveTestRoomMember(otherUsersRoom, userRepository.saveTestUser())

        // When & Then
        getRoomViewerStates(listOf(otherUsersRoom.id, UUID.randomUUID(), joinedRoom.id, otherUsersRoom.id))
            .statusCode(HttpStatus.OK.value())
            .body(
                "data",
                contains(
                    mapOf("roomId" to otherUsersRoom.id.toString(), "isJoined" to false, "isMuted" to false),
                    mapOf("roomId" to joinedRoom.id.toString(), "isJoined" to true, "isMuted" to false),
                ),
            )
    }

    @Test
    @DisplayName("방 101개의 내 상태를 한 번에 물으면 400을 받는다")
    fun getRoomViewerStates_101Rooms_returnsBadRequest() {
        getRoomViewerStates(List(101) { UUID.randomUUID() })
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
    }

    @Test
    @DisplayName("로그인하지 않고 방의 내 상태를 물으면 401을 받는다")
    fun getRoomViewerStates_anonymous_returnsUnauthorized() {
        getRoomViewerStates(listOf(UUID.randomUUID()), requester = null)
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
    }

    @Test
    @DisplayName("방 100개의 내 상태를 SQL 한 번으로 읽는다")
    fun getRoomViewerStates_100Rooms_executesSingleSqlStatement() {
        // Given
        val rooms = (1..100).map { tagRepository.saveTestRoom("방 $it") }
        rooms.forEach { roomMemberRepository.saveTestRoomMember(it, viewer) }

        // When
        val statementCount =
            sqlStatementCounter.countStatements {
                getRoomViewerStates(rooms.map { it.id }).statusCode(HttpStatus.OK.value()).body("data.size()", equalTo(100))
            }

        // Then
        assertThat(statementCount).isEqualTo(1)
    }

    private fun getRoomViewerStates(
        roomIds: List<UUID?>,
        requester: User? = viewer,
    ): ValidatableResponse = jwtTokenProvider.requestAs(requester).queryParam("roomIds", roomIds).get("/api/rooms/me/states").then()
}
