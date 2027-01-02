package com.techtaurant.mainserver.realtime.application

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.realtime.RealtimeIntegrationTest
import com.techtaurant.mainserver.realtime.TestEventStream
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("방의 지금 대화 중인 사람 수 실시간 통합 테스트")
class RoomOnlineCountRealtimeIntegrationTest : RealtimeIntegrationTest() {
    @Autowired
    private lateinit var testUserRepository: UserRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var heartbeatScheduler: RealtimeHeartbeatScheduler

    private val otherUser by lazy { testUserRepository.saveTestUser() }
    private val room by lazy { tagRepository.saveTestRoom("Kotlin") }
    private val otherRoom by lazy { tagRepository.saveTestRoom("Spring") }

    @Test
    @DisplayName("방 화면을 연 연결은 심장 박동을 기다리지 않고 나를 포함한 지금 수를 받는다")
    fun openEventStream_roomScreen_receivesCurrentCountAtOnce() {
        // When & Then
        val firstStream = openRoom(room)
        assertThat(receiveOnlineCounts(listOf(firstStream)).single()).isNotEmpty().containsOnly(onlineCountOf(room, 1))

        // When & Then
        val secondStream = openRoom(room, viewer = otherUser)
        assertThat(receiveOnlineCounts(listOf(secondStream)).single()).isNotEmpty().containsOnly(onlineCountOf(room, 2))
    }

    @Test
    @DisplayName("다른 사람이 들어온 뒤 심장 박동이 돌면 그 방을 보는 연결만 바뀐 수를 받고, 바뀌지 않으면 다시 받지 않는다")
    fun sendHeartbeats_onlineCountChanged_sendsOnlyToViewersOfChangedRoom() {
        // Given
        val streams =
            listOf(
                openRoom(room),
                openRoom(room),
                openRoom(otherRoom, viewer = testUserRepository.saveTestUser()),
                openConnected(),
            )
        heartbeatScheduler.sendHeartbeats()
        receiveOnlineCounts(streams)

        // When
        val joinedStreams = streams + openRoom(room, viewer = otherUser)
        heartbeatScheduler.sendHeartbeats()

        // Then
        val (firstTabCounts, secondTabCounts, otherRoomCounts, homeCounts, joinerCounts) = receiveOnlineCounts(joinedStreams)
        val changedCount = listOf(onlineCountOf(room, 2))
        assertThat(firstTabCounts).isEqualTo(changedCount)
        assertThat(secondTabCounts).isEqualTo(changedCount)
        assertThat(otherRoomCounts).isEmpty()
        assertThat(homeCounts).isEmpty()
        assertThat(joinerCounts).isNotEmpty().containsOnly(onlineCountOf(room, 2))

        // When & Then
        heartbeatScheduler.sendHeartbeats()
        assertThat(receiveOnlineCounts(joinedStreams)).containsOnly(emptyList())
    }

    private fun openRoom(
        room: Tag,
        viewer: User = user,
    ): TestEventStream = openConnected(viewer = viewer, screen = "roomId" to requireNotNull(room.id))

    // 모두에게 보낸 마지막 이벤트가 올 때까지 받은 것을 모은다.
    private fun receiveOnlineCounts(streams: List<TestEventStream>): List<List<Map<String, Any>>> {
        val userIds = testUserRepository.findAll().map { it.id!! }.toSet()
        connectionRegistry.sendToUsers(userIds, RealtimeEvent("all-sent", emptyMap<String, Any>()))
        return streams.map { stream ->
            generateSequence { stream.nextEvent() }.takeWhile { it.name != "all-sent" }
                .filter { it.name == "room-online-count-changed" }
                .map { jacksonObjectMapper().readValue<Map<String, Any>>(it.data!!) }
                .toList()
        }
    }

    private fun onlineCountOf(
        room: Tag,
        onlineCount: Int,
    ): Map<String, Any> = mapOf("roomId" to room.id.toString(), "onlineCount" to onlineCount)
}
