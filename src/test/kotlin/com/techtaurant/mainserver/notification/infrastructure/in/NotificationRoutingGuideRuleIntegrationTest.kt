package com.techtaurant.mainserver.notification.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import io.restassured.RestAssured.given
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("알림 이동 안내 문서의 이동 규칙 통합 테스트")
class NotificationRoutingGuideRuleIntegrationTest : IntegrationTest() {
    @Test
    @DisplayName("안내 문서는 이동 규칙을 먼저 확인할 것부터 순서대로 적고, 모르는 종류의 알림에서 목록에 머무르라고 하지 않는다")
    fun getRoutingGuide_listsMoveRulesInPriorityOrderUpToActorProfile() {
        // When
        val guideText = getGuideHtml().replace(Regex("<[^>]+>"), "")

        // Then
        assertThat(guideText).containsSubsequence("lineId", FIRST_RULE_DESTINATION, LAST_RULE_DESTINATION)
        assertThat(guideText.substringAfter(FIRST_RULE_DESTINATION).substringBefore(LAST_RULE_DESTINATION)).containsSubsequence(
            "MESSAGE",
            "roomId",
            "방의 그 메시지",
            "REVIEW_DRAFT",
            "에이전트 화면의 검토 목록",
            "COMMENT",
            "글의 댓글",
            "CONTENT_DELETED_BY_ADMIN",
            "ORGANIZATION",
            "조직 화면",
            "ORGANIZATION_JOIN_REQUESTED",
            "가입 요청 탭",
        )
        assertThat(guideText).doesNotContain("알림 목록에 머무릅니다")
    }

    @Test
    @DisplayName("조직 초대는 조직 화면으로, 가입 요청은 조직 화면의 가입 요청 탭으로 안내하고, 새 화면에 없는 초대·요청 강조는 안내하지 않는다")
    fun getRoutingGuide_organizationInviteAndJoinRequest_guidesToOrganizationScreen() {
        // When
        val guideHtml = getGuideHtml()

        // Then
        val inviteGuide = typeRowOf(guideHtml, "ORGANIZATION_INVITE")
        val joinRequestGuide = typeRowOf(guideHtml, "ORGANIZATION_JOIN_REQUESTED")
        assertThat(inviteGuide).contains("조직 화면").doesNotContain("강조", "organization-invites")
        assertThat(joinRequestGuide).contains("조직 화면", "가입 요청 탭").doesNotContain("강조")
    }

    private fun getGuideHtml(): String = given().get("/open-api/docs/notifications").then().statusCode(200).extract().asString()

    private fun typeRowOf(
        guideHtml: String,
        type: String,
    ): String = guideHtml.split("<tr>").first { it.trimStart().startsWith("<td><code>$type</code></td>") }.substringBefore("</tr>")

    private companion object {
        const val FIRST_RULE_DESTINATION = "글의 그 줄"
        const val LAST_RULE_DESTINATION = "행동한 사람의 프로필"
    }
}
