package com.techtaurant.mainserver.realtime.application

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@DisplayName("방의 지금 대화 중인 사람 세기")
class RoomOnlineCounterTest {
    private val counter = RoomOnlineCounter()
    private val roomId = UUID.randomUUID()
    private val connectionKey = RealtimeConnectionKey(UUID.randomUUID(), UUID.randomUUID())
    private val disconnectedAt = Instant.parse("2026-01-01T00:00:00Z")

    @Test
    @DisplayName("끊김을 알아챈 지 29초인 사람은 세고 31초인 사람은 세지 않는다")
    fun countOnlineUsersByRoomIds_afterDisconnect_countsForThirtySeconds() {
        // Given
        counter.openConnection(connectionKey, roomId)

        // When
        counter.disconnectConnection(connectionKey, disconnectedAt)

        // Then
        assertThat(listOf(countAfter(29), countAfter(31))).containsExactly(1, 0)
    }

    @Test
    @DisplayName("끊김을 알아챈 지 29초에 같은 connectionId로 다시 연결하면 유예 시간이 지나도 계속 1이다")
    fun openConnection_reconnectWithinGracePeriod_keepsCounting() {
        // Given
        counter.openConnection(connectionKey, roomId)
        counter.disconnectConnection(connectionKey, disconnectedAt)
        val countBeforeReconnect = countAfter(29)

        // When
        counter.openConnection(connectionKey, roomId)

        // Then
        assertThat(listOf(countBeforeReconnect, countAfter(29), countAfter(31), countAfter(3600))).containsExactly(1, 1, 1, 1)
    }

    @Test
    @DisplayName("끊긴 사람이 유예 중에 같은 connectionId로 다른 방을 열면 앞 방에서 바로 빠진다")
    fun openConnection_anotherRoomWithinGracePeriod_leavesPreviousRoomAtOnce() {
        // Given
        val nextRoomId = UUID.randomUUID()
        counter.openConnection(connectionKey, roomId)
        counter.disconnectConnection(connectionKey, disconnectedAt)

        // When
        counter.openConnection(connectionKey, nextRoomId)

        // Then
        val countByRoomId = counter.countOnlineUsersByRoomIds(listOf(roomId, nextRoomId), disconnectedAt.plusSeconds(10))
        assertThat(countByRoomId).containsEntry(roomId, 0).containsEntry(nextRoomId, 1)
    }

    private fun countAfter(seconds: Long): Int =
        counter.countOnlineUsersByRoomIds(listOf(roomId), disconnectedAt.plusSeconds(seconds)).getValue(roomId)
}
