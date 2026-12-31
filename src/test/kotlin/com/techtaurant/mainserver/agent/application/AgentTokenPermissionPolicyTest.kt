package com.techtaurant.mainserver.agent.application

import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.agent.mcp.AuthenticatedAgentToken
import com.techtaurant.mainserver.common.exception.ApiException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.util.UUID

@DisplayName("에이전트 토큰의 방 권한")
class AgentTokenPermissionPolicyTest {
    @ParameterizedTest
    @CsvSource("unrestricted,true,true", "both,true,true", "one,false,true", "other,false,false", "deleted,false,false")
    @DisplayName("선택한 두 방을 모두 허용하는 경우와 하나라도 허용하는 경우를 구별하고 거절하면 13022를 준다")
    fun checkRooms_selectedTwoRooms_enforcesAllAndAny(
        restriction: String,
        allAllowed: Boolean,
        anyAllowed: Boolean,
    ) {
        // Given
        val selected = listOf(UUID.randomUUID(), UUID.randomUUID())
        val allowed =
            when (restriction) {
                "unrestricted" -> null
                "both" -> selected.toSet()
                "one" -> setOf(selected.last())
                "other" -> setOf(UUID.randomUUID())
                "deleted" -> emptySet()
                else -> error(restriction)
            }
        val token = AuthenticatedAgentToken(UUID.randomUUID(), UUID.randomUUID(), setOf(AgentTokenScope.REPLY), allowed)

        // When
        val all = catchThrowable { AgentTokenPermissionPolicy.requireAllRoomsAllowed(token, selected) }
        val any = catchThrowable { AgentTokenPermissionPolicy.requireAnyRoomAllowed(token, selected) }

        // Then
        assertAll({ assertPermission(all, allAllowed) }, { assertPermission(any, anyAllowed) })
    }

    private fun assertPermission(
        failure: Throwable?,
        allowed: Boolean,
    ) {
        if (allowed) {
            assertThat(failure).isNull()
        } else {
            assertThat(failure).isInstanceOfSatisfying(ApiException::class.java) {
                assertThat(it.status.getCustomStatusCode()).isEqualTo(13022)
            }
        }
    }
}
