package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("조직 이름 사용 가능 여부 통합 테스트")
class OrganizationNameAvailabilityIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("앞뒤 공백을 빼고 대소문자를 무시해 같은 이름이면 사용할 수 없고, 가운데 공백이 다르면 다른 이름이다")
    fun getNameAvailability_comparesTrimmedNameIgnoringCase() {
        // Given
        organizationRepository.saveTestOrganization(name = "Tech Kitchen")
        val user = userRepository.saveTestUser()

        // When & Then
        getNameAvailability(user, name = "  tECH kITCHEN  ")
            .statusCode(HttpStatus.OK.value())
            .body("data.isAvailable", equalTo(false))
        getNameAvailability(user, name = "TechKitchen")
            .statusCode(HttpStatus.OK.value())
            .body("data.isAvailable", equalTo(true))
    }

    @Test
    @DisplayName("excludeOrganizationId로 뺀 조직의 이름은 중복으로 보지 않지만 다른 조직의 이름은 중복이다")
    fun getNameAvailability_excludeOrganizationId_ignoresOnlyThatOrganization() {
        // Given
        val organization = organizationRepository.saveTestOrganization(name = "Tech Kitchen")
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른 조직")
        val user = userRepository.saveTestUser()

        // When & Then
        getNameAvailability(user, name = "tech kitchen", excludeOrganizationId = organization.id)
            .statusCode(HttpStatus.OK.value())
            .body("data.isAvailable", equalTo(true))
        getNameAvailability(user, name = "tech kitchen", excludeOrganizationId = otherOrganization.id)
            .statusCode(HttpStatus.OK.value())
            .body("data.isAvailable", equalTo(false))
    }

    @Test
    @DisplayName("공백뿐인 이름은 400을 돌려준다")
    fun getNameAvailability_blankName_returnsBadRequest() {
        getNameAvailability(userRepository.saveTestUser(), name = "   ")
            .statusCode(HttpStatus.BAD_REQUEST.value())
    }

    @Test
    @DisplayName("로그인하지 않으면 401을 돌려준다")
    fun getNameAvailability_withoutLogin_returnsUnauthorized() {
        getNameAvailability(viewer = null, name = "Tech Kitchen")
            .statusCode(HttpStatus.UNAUTHORIZED.value())
    }

    private fun getNameAvailability(
        viewer: User?,
        name: String,
        excludeOrganizationId: UUID? = null,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(viewer)
            .queryParam("name", name)
            .apply { excludeOrganizationId?.let { queryParam("excludeOrganizationId", it) } }
            .`when`()
            .get("/api/organizations/name-availability")
            .then()
}
