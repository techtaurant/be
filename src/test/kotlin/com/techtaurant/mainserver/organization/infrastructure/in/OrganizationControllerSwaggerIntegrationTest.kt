package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.user.enums.UserStatus
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("조직 Swagger 문서")
class OrganizationControllerSwaggerIntegrationTest : IntegrationTest() {
    private val objectMapper = jacksonObjectMapper()

    @Test
    @DisplayName("조직 API 문서는 서비스가 던지는 업무 오류를 인증 오류에 덮이지 않고 응답 예시로 노출한다")
    fun organizationApis_documentBusinessErrors() {
        // Given
        val expectedErrors =
            listOf(
                DocumentedError(path = ORGANIZATIONS_PATH, method = "post", httpStatusCode = "404", status = UserStatus.USER_NOT_FOUND),
                DocumentedError(
                    path = ORGANIZATIONS_PATH,
                    method = "post",
                    httpStatusCode = "409",
                    status = OrganizationStatus.ORGANIZATION_NAME_ALREADY_EXISTS,
                ),
                DocumentedError(
                    path = ORGANIZATION_PATH,
                    method = "patch",
                    httpStatusCode = "403",
                    status = OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
                ),
                DocumentedError(
                    path = ORGANIZATION_PATH,
                    method = "patch",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_PATH,
                    method = "patch",
                    httpStatusCode = "404",
                    status = DefaultStatus.NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_PATH,
                    method = "patch",
                    httpStatusCode = "409",
                    status = OrganizationStatus.ORGANIZATION_NAME_ALREADY_EXISTS,
                ),
                DocumentedError(
                    path = ORGANIZATION_FOLLOW_PATH,
                    method = "post",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_FOLLOW_PATH,
                    method = "post",
                    httpStatusCode = "404",
                    status = UserStatus.USER_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_FOLLOW_PATH,
                    method = "delete",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_MEMBER_PATH,
                    method = "patch",
                    httpStatusCode = "403",
                    status = OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
                ),
                DocumentedError(
                    path = ORGANIZATION_MEMBER_PATH,
                    method = "patch",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_MEMBER_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_MEMBER_PATH,
                    method = "patch",
                    httpStatusCode = "409",
                    status = OrganizationStatus.ORGANIZATION_LAST_ADMIN_CANNOT_BE_REMOVED,
                ),
                DocumentedError(
                    path = ORGANIZATION_MEMBER_PATH,
                    method = "delete",
                    httpStatusCode = "403",
                    status = OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
                ),
                DocumentedError(
                    path = ORGANIZATION_MEMBER_PATH,
                    method = "delete",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_MEMBER_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_MEMBER_PATH,
                    method = "delete",
                    httpStatusCode = "409",
                    status = OrganizationStatus.ORGANIZATION_LAST_ADMIN_CANNOT_BE_REMOVED,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITES_PATH,
                    method = "post",
                    httpStatusCode = "403",
                    status = OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITES_PATH,
                    method = "post",
                    httpStatusCode = "404",
                    status = UserStatus.USER_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITES_PATH,
                    method = "get",
                    httpStatusCode = "403",
                    status = OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITE_PATH,
                    method = "delete",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITE_CANDIDATES_PATH,
                    method = "get",
                    httpStatusCode = "403",
                    status = OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITE_ACCEPT_PATH,
                    method = "post",
                    httpStatusCode = "403",
                    status = OrganizationStatus.ORGANIZATION_INVITE_INVITEE_MISMATCH,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITE_ACCEPT_PATH,
                    method = "post",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_INVITE_NOT_FOUND,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITE_ACCEPT_PATH,
                    method = "post",
                    httpStatusCode = "410",
                    status = OrganizationStatus.ORGANIZATION_INVITE_EXPIRED,
                ),
                DocumentedError(
                    path = ORGANIZATION_INVITE_DECLINE_PATH,
                    method = "post",
                    httpStatusCode = "410",
                    status = OrganizationStatus.ORGANIZATION_INVITE_EXPIRED,
                ),
                DocumentedError(
                    path = OPEN_ORGANIZATION_PATH,
                    method = "get",
                    httpStatusCode = "401",
                    status = JwtStatus.ACCESS_TOKEN_EXPIRED,
                ),
                DocumentedError(
                    path = OPEN_ORGANIZATION_PATH,
                    method = "get",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_NOT_FOUND,
                ),
                DocumentedError(
                    path = OPEN_ORGANIZATION_MEMBERS_PATH,
                    method = "get",
                    httpStatusCode = "401",
                    status = JwtStatus.ACCESS_TOKEN_EXPIRED,
                ),
                DocumentedError(
                    path = OPEN_ORGANIZATION_MEMBERS_PATH,
                    method = "get",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_NOT_FOUND,
                ),
                DocumentedError(
                    path = OPEN_ORGANIZATION_CATEGORIES_PATH,
                    method = "get",
                    httpStatusCode = "404",
                    status = OrganizationStatus.ORGANIZATION_NOT_FOUND,
                ),
            )

        // When
        val paths = getOpenApiDocs().path("paths")
        val missingErrors = expectedErrors.filterNot { error -> documents(paths, error) }

        // Then
        assertThat(missingErrors).describedAs("응답 예시에 빠진 오류").isEmpty()
    }

    @Test
    @DisplayName("글 목록과 카테고리 조회 API의 operationId는 서로 겹치지 않아 번호가 붙지 않는다")
    fun postListAndCategoryApis_haveUniqueOperationIds() {
        // Given
        val expectedOperationIds = listOf("getPosts", "searchCategories", "getOrganizationPosts", "searchOrganizationCategories")
        val expectedOrNumberedOperationId = Regex("(${expectedOperationIds.joinToString("|")})(_?\\d+)?")

        // When
        val operationIds = getOpenApiDocs().path("paths").findValuesAsText("operationId")

        // Then
        assertThat(operationIds.filter(expectedOrNumberedOperationId::matches))
            .containsExactlyInAnyOrderElementsOf(expectedOperationIds)
    }

    private fun documents(
        paths: JsonNode,
        error: DocumentedError,
    ): Boolean =
        paths
            .path(error.path)
            .path(error.method)
            .path("responses")
            .path(error.httpStatusCode)
            .path("content")
            .path("application/json")
            .path("examples")
            .any { example -> example.path("value").path("status").asInt() == error.status.getCustomStatusCode() }

    private fun getOpenApiDocs(): JsonNode =
        objectMapper.readTree(
            RestAssured
                .given()
                .`when`()
                .get("/v3/api-docs")
                .then()
                .statusCode(200)
                .extract()
                .asString(),
        )

    private companion object {
        const val ORGANIZATIONS_PATH = "/api/organizations"
        const val ORGANIZATION_PATH = "/api/organizations/{organizationId}"
        const val ORGANIZATION_FOLLOW_PATH = "/api/organizations/{organizationId}/follow"
        const val ORGANIZATION_MEMBER_PATH = "/api/organizations/{organizationId}/members/{targetUserId}"
        const val ORGANIZATION_INVITES_PATH = "/api/organizations/{organizationId}/invites"
        const val ORGANIZATION_INVITE_PATH = "/api/organizations/{organizationId}/invites/{inviteId}"
        const val ORGANIZATION_INVITE_CANDIDATES_PATH = "/api/organizations/{organizationId}/invite-candidates"
        const val ORGANIZATION_INVITE_ACCEPT_PATH = "/api/organization-invites/{inviteId}/accept"
        const val ORGANIZATION_INVITE_DECLINE_PATH = "/api/organization-invites/{inviteId}/decline"
        const val OPEN_ORGANIZATION_PATH = "/open-api/organizations/{organizationId}"
        const val OPEN_ORGANIZATION_MEMBERS_PATH = "/open-api/organizations/{organizationId}/members"
        const val OPEN_ORGANIZATION_CATEGORIES_PATH = "/open-api/organizations/{organizationId}/categories"
    }

    private data class DocumentedError(
        val path: String,
        val method: String,
        val httpStatusCode: String,
        val status: StatusIfs,
    )
}
