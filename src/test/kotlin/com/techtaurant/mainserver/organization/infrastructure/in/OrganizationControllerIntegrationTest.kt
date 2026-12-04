package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.organization.application.OrganizationWriteService
import com.techtaurant.mainserver.organization.dto.CreateOrganizationRequest
import com.techtaurant.mainserver.organization.dto.UpdateOrganizationRequest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID
import java.util.stream.Stream

@DisplayName("OrganizationController 통합 테스트")
class OrganizationControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationWriteService: OrganizationWriteService

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("조직을 만들면 만든 사람이 ADMIN 멤버로 등록되고 이름 앞뒤 공백은 제거된다")
    fun createOrganization_registersCreatorAsAdminAndTrimsName() {
        // Given
        val creator = saveUser(UserRole.USER)

        // When
        val organizationId =
            createdOrganizationId(postOrganization(creator, CreateOrganizationRequest(name = "  테크식당  ", description = "기술 이야기")))

        // Then
        val organization = organizationRepository.findById(organizationId).orElseThrow()
        assertThat(organization.name).isEqualTo("테크식당")
        assertThat(organization.description).isEqualTo("기술 이야기")
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, creator.id!!)!!.role)
            .isEqualTo(OrganizationRole.ADMIN)
        assertThat(organizationMemberRepository.findAllByOrganizationId(organizationId)).hasSize(1)
    }

    @Test
    @DisplayName("COMPANY 계정도 조직을 만들 수 있다")
    fun createOrganization_companyAccount_success() {
        // Given
        val company = saveUser(UserRole.COMPANY)

        // When
        val organizationId = createdOrganizationId(postOrganization(company, CreateOrganizationRequest(name = "회사조직")))

        // Then
        assertThat(organizationMemberRepository.findByOrganizationIdAndUserId(organizationId, company.id!!)!!.role)
            .isEqualTo(OrganizationRole.ADMIN)
    }

    @Test
    @DisplayName("인증 없이 조직을 만들면 401을 반환한다")
    fun createOrganization_withoutAuthentication_returnsUnauthorized() {
        // When & Then
        given()
            .contentType("application/json")
            .body(CreateOrganizationRequest(name = "테크식당"))
            .`when`()
            .post("/api/organizations")
            .then()
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
        assertThat(countRows("organizations")).isZero()
    }

    @Test
    @DisplayName("탈퇴한 사용자의 토큰으로 조직을 만들면 404를 반환하고 조직도 만들어지지 않는다")
    fun createOrganization_withdrawnUser_returnsNotFound() {
        // Given
        val withdrawnUser = saveUser(UserRole.USER)
        val accessToken = accessTokenOf(withdrawnUser)
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", withdrawnUser.id)

        // When & Then
        given()
            .contentType("application/json")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
            .body(CreateOrganizationRequest(name = "테크식당"))
            .`when`()
            .post("/api/organizations")
            .then()
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(UserStatus.USER_NOT_FOUND.getCustomStatusCode()))
        assertThat(countRows("organizations")).isZero()
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = ["", "   "])
    @DisplayName("소개를 비우거나 공백만 보내면 소개 없이 저장한다")
    fun createOrganization_blankDescription_storesNull(blankDescription: String) {
        // Given
        val creator = saveUser(UserRole.USER)

        // When
        val organizationId =
            createdOrganizationId(postOrganization(creator, CreateOrganizationRequest(name = "소개없는조직", description = blankDescription)))

        // Then
        assertThat(organizationRepository.findById(organizationId).orElseThrow().description).isNull()
    }

    @Test
    @DisplayName("소개가 정확히 100자면 그대로 저장한다")
    fun createOrganization_maxLengthDescription_stores() {
        // Given
        val creator = saveUser(UserRole.USER)
        val description = "가".repeat(100)

        // When
        val organizationId =
            createdOrganizationId(postOrganization(creator, CreateOrganizationRequest(name = "테크식당", description = description)))

        // Then
        assertThat(organizationRepository.findById(organizationId).orElseThrow().description).isEqualTo(description)
    }

    @Test
    @DisplayName("대소문자만 다른 이름으로 조직을 만들면 409를 반환하고 조직도 멤버도 늘지 않는다")
    fun createOrganization_nameDiffersOnlyByCase_returnsConflict() {
        // Given
        val creator = saveUser(UserRole.USER)
        val otherCreator = saveUser(UserRole.USER)
        postOrganization(creator, CreateOrganizationRequest(name = "Techtaurant")).statusCode(HttpStatus.CREATED.value())

        // When & Then
        postOrganization(otherCreator, CreateOrganizationRequest(name = "  TECHTAURANT "))
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NAME_ALREADY_EXISTS.getCustomStatusCode()))
        assertThat(countRows("organizations")).isEqualTo(1)
        assertThat(countRows("organization_members")).isEqualTo(1)
    }

    @Test
    @DisplayName("이름 중복이 아닌 제약 위반은 409로 바꾸지 않고 그대로 던지며 조직도 만들어지지 않는다")
    fun createOrganization_nonNameConstraintViolation_isRethrown() {
        // Given
        val creator = saveUser(UserRole.USER)
        val request = CreateOrganizationRequest(name = "테크식당", description = "가".repeat(101))

        // When & Then
        assertThatThrownBy { organizationWriteService.createOrganization(creator.id!!, request) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
        assertThat(countRows("organizations")).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidNames")
    @DisplayName("공백을 뺀 이름이 규칙을 어기면 400을 반환하고 조직을 만들지 않는다")
    fun createOrganization_invalidName_returnsBadRequest(
        caseName: String,
        invalidName: String,
    ) {
        // Given
        val creator = saveUser(UserRole.USER)

        // When & Then
        postOrganization(creator, CreateOrganizationRequest(name = invalidName))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
            .body("data.errors.name", equalTo(NAME_RULE_MESSAGE))
        assertThat(countRows("organizations")).isZero()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validNames")
    @DisplayName("공백을 뺀 이름이 규칙을 지키면 공백을 뺀 이름으로 조직을 만든다")
    fun createOrganization_validName_storesTrimmedName(
        caseName: String,
        rawName: String,
        storedName: String,
    ) {
        // Given
        val creator = saveUser(UserRole.USER)

        // When
        val organizationId = createdOrganizationId(postOrganization(creator, CreateOrganizationRequest(name = rawName)))

        // Then
        assertThat(organizationRepository.findById(organizationId).orElseThrow().name).isEqualTo(storedName)
    }

    @Test
    @DisplayName("소개가 100자를 넘으면 400을 반환하고 조직을 만들지 않는다")
    fun createOrganization_longDescription_returnsBadRequest() {
        // Given
        val creator = saveUser(UserRole.USER)

        // When & Then
        postOrganization(creator, CreateOrganizationRequest(name = "테크식당", description = "가".repeat(101)))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("data.errors.description", equalTo(DESCRIPTION_RULE_MESSAGE))
        assertThat(countRows("organizations")).isZero()
    }

    @Test
    @DisplayName("ADMIN은 이름과 소개를 수정할 수 있고 이름 앞뒤 공백은 제거된다")
    fun updateOrganization_admin_updatesNameAndDescription() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = "기존 소개", user = admin, role = OrganizationRole.ADMIN)

        // When
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(name = " 새이름 ", description = "새 소개"))
            .statusCode(HttpStatus.OK.value())
            .body("status", equalTo(HttpStatus.OK.value()))

        // Then
        val updated = organizationRepository.findById(organization.id!!).orElseThrow()
        assertThat(updated.name).isEqualTo("새이름")
        assertThat(updated.description).isEqualTo("새 소개")
    }

    @Test
    @DisplayName("이름만 보내면 소개는 바꾸지 않는다")
    fun updateOrganization_nameOnly_keepsDescription() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = "기존 소개", user = admin, role = OrganizationRole.ADMIN)

        // When
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(name = "바뀐이름")).statusCode(HttpStatus.OK.value())

        // Then
        val updated = organizationRepository.findById(organization.id!!).orElseThrow()
        assertThat(updated.name).isEqualTo("바뀐이름")
        assertThat(updated.description).isEqualTo("기존 소개")
    }

    @Test
    @DisplayName("빈 소개를 보내면 소개를 지우고 이름은 바꾸지 않는다")
    fun updateOrganization_blankDescription_clearsDescriptionAndKeepsName() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = "기존 소개", user = admin, role = OrganizationRole.ADMIN)

        // When
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(description = "")).statusCode(HttpStatus.OK.value())

        // Then
        val updated = organizationRepository.findById(organization.id!!).orElseThrow()
        assertThat(updated.name).isEqualTo("테크식당")
        assertThat(updated.description).isNull()
    }

    @Test
    @DisplayName("소개가 정확히 100자면 그대로 수정한다")
    fun updateOrganization_maxLengthDescription_updates() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = null, user = admin, role = OrganizationRole.ADMIN)
        val description = "가".repeat(100)

        // When
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(description = description)).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().description).isEqualTo(description)
    }

    @Test
    @DisplayName("인증 없이 조직을 수정하면 401을 반환하고 조직은 바뀌지 않는다")
    fun updateOrganization_withoutAuthentication_returnsUnauthorized() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = null, user = admin, role = OrganizationRole.ADMIN)

        // When & Then
        given()
            .contentType("application/json")
            .body(UpdateOrganizationRequest(name = "바뀐이름"))
            .`when`()
            .patch("/api/organizations/{organizationId}", organization.id)
            .then()
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().name).isEqualTo("테크식당")
    }

    @Test
    @DisplayName("바꿀 항목이 없는 요청은 200을 반환하고 조직을 바꾸지 않는다")
    fun updateOrganization_emptyRequest_changesNothing() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = "기존 소개", user = admin, role = OrganizationRole.ADMIN)

        // When & Then
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest()).statusCode(HttpStatus.OK.value())
        organizationRepository.findById(organization.id!!).orElseThrow().let {
            assertThat(it.name).isEqualTo("테크식당")
            assertThat(it.description).isEqualTo("기존 소개")
        }
    }

    @Test
    @DisplayName("자기 조직의 이름을 대소문자만 바꿔 수정해도 409가 아니다")
    fun updateOrganization_sameNameWithDifferentCase_success() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "Techtaurant", description = null, user = admin, role = OrganizationRole.ADMIN)

        // When & Then
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(name = "TECHTAURANT")).statusCode(HttpStatus.OK.value())
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().name).isEqualTo("TECHTAURANT")
    }

    @Test
    @DisplayName("MEMBER가 수정하면 403을 반환하고 조직은 바뀌지 않는다")
    fun updateOrganization_member_returnsForbidden() {
        // Given
        val admin = saveUser(UserRole.USER)
        val member = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = "기존 소개", user = admin, role = OrganizationRole.ADMIN)
        organizationMemberRepository.save(OrganizationMember(organization = organization, user = member, role = OrganizationRole.MEMBER))

        // When & Then
        patchOrganization(member, organization.id!!, UpdateOrganizationRequest(name = "바뀐이름"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().name).isEqualTo("테크식당")
    }

    @Test
    @DisplayName("멤버가 아닌 사용자가 수정하면 403을 반환하고 조직은 바뀌지 않는다")
    fun updateOrganization_nonMember_returnsForbidden() {
        // Given
        val admin = saveUser(UserRole.USER)
        val outsider = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = "기존 소개", user = admin, role = OrganizationRole.ADMIN)

        // When & Then
        patchOrganization(outsider, organization.id!!, UpdateOrganizationRequest(name = "바뀐이름"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().name).isEqualTo("테크식당")
    }

    @Test
    @DisplayName("없는 조직을 수정하면 404를 반환한다")
    fun updateOrganization_missingOrganization_returnsNotFound() {
        // Given
        val requester = saveUser(UserRole.USER)

        // When & Then
        patchOrganization(requester, UUID.randomUUID(), UpdateOrganizationRequest(name = "바뀐이름"))
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("다른 조직이 쓰는 이름으로 수정하면 409를 반환하고 이름은 그대로다")
    fun updateOrganization_nameUsedByOtherOrganization_returnsConflict() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = null, user = admin, role = OrganizationRole.ADMIN)
        saveOrganizationWithMember(name = "다른조직", description = null, user = saveUser(UserRole.USER), role = OrganizationRole.ADMIN)

        // When & Then
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(name = "다른조직"))
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NAME_ALREADY_EXISTS.getCustomStatusCode()))
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().name).isEqualTo("테크식당")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidNames")
    @DisplayName("수정할 이름이 규칙을 어기면 400을 반환하고 이름은 그대로다")
    fun updateOrganization_invalidName_returnsBadRequest(
        caseName: String,
        invalidName: String,
    ) {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = null, user = admin, role = OrganizationRole.ADMIN)

        // When & Then
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(name = invalidName))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
            .body("data.errors.name", equalTo(NAME_RULE_MESSAGE))
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().name).isEqualTo("테크식당")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validNames")
    @DisplayName("수정할 이름이 규칙을 지키면 공백을 뺀 이름으로 바뀐다")
    fun updateOrganization_validName_storesTrimmedName(
        caseName: String,
        rawName: String,
        storedName: String,
    ) {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = null, user = admin, role = OrganizationRole.ADMIN)

        // When
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(name = rawName)).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().name).isEqualTo(storedName)
    }

    @Test
    @DisplayName("수정할 소개가 100자를 넘으면 400을 반환하고 소개는 그대로다")
    fun updateOrganization_longDescription_returnsBadRequest() {
        // Given
        val admin = saveUser(UserRole.USER)
        val organization = saveOrganizationWithMember(name = "테크식당", description = "기존 소개", user = admin, role = OrganizationRole.ADMIN)

        // When & Then
        patchOrganization(admin, organization.id!!, UpdateOrganizationRequest(description = "가".repeat(101)))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("data.errors.description", equalTo(DESCRIPTION_RULE_MESSAGE))
        assertThat(organizationRepository.findById(organization.id!!).orElseThrow().description).isEqualTo("기존 소개")
    }

    private fun postOrganization(
        requester: User,
        request: CreateOrganizationRequest,
    ): ValidatableResponse =
        given()
            .contentType("application/json")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessTokenOf(requester))
            .body(request)
            .`when`()
            .post("/api/organizations")
            .then()

    private fun patchOrganization(
        requester: User,
        organizationId: UUID,
        request: UpdateOrganizationRequest,
    ): ValidatableResponse =
        given()
            .contentType("application/json")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessTokenOf(requester))
            .body(request)
            .`when`()
            .patch("/api/organizations/{organizationId}", organizationId)
            .then()

    private fun createdOrganizationId(response: ValidatableResponse): UUID {
        val organizationId = response.statusCode(HttpStatus.CREATED.value()).extract().path<String>("data.id")
        return UUID.fromString(organizationId)
    }

    private fun accessTokenOf(user: User): String = jwtTokenProvider.createAccessToken(user.id!!, user.role)

    private fun saveOrganizationWithMember(
        name: String,
        description: String?,
        user: User,
        role: OrganizationRole,
    ): Organization {
        val organization =
            organizationRepository.save(Organization(name = name, description = description, logoAttachmentId = null))
        organizationMemberRepository.save(OrganizationMember(organization = organization, user = user, role = role))
        return organization
    }

    private fun saveUser(role: UserRole): User =
        userRepository.save(
            User(
                name = "사용자-${UUID.randomUUID()}",
                email = "user-${UUID.randomUUID()}@example.com",
                provider = OAuthProvider.GOOGLE,
                identifier = "user-id-${UUID.randomUUID()}",
                role = role,
                profileImageUrl = "https://example.com/profile.jpg",
            ),
        )

    private fun countRows(tableName: String): Long =
        requireNotNull(jdbcTemplate.queryForObject("SELECT count(*) FROM $tableName", Long::class.java))

    companion object {
        private const val EMOJI = "\uD83D\uDE00"
        private const val NAME_RULE_MESSAGE = "조직 이름은 앞뒤 공백을 뺀 2자 이상 30자 이하여야 합니다"
        private const val DESCRIPTION_RULE_MESSAGE = "조직 소개는 최대 100자까지 가능합니다"

        @JvmStatic
        fun invalidNames(): Stream<Arguments> =
            Stream.of(
                Arguments.of("빈 문자열", ""),
                Arguments.of("공백뿐", "   "),
                Arguments.of("1자", "가"),
                Arguments.of("앞뒤 공백을 빼면 1자", "  가  "),
                Arguments.of("앞뒤 전각 공백을 빼면 1자", "\u3000가\u3000"),
                Arguments.of("trim이 지우는 제어 문자를 빼면 1자", "\u001F가"),
                Arguments.of("31자", "가".repeat(31)),
                Arguments.of("trim이 지우지 않는 문자를 더한 31자", "\u0085" + "가".repeat(30)),
                Arguments.of("이모지 31개", EMOJI.repeat(31)),
            )

        @JvmStatic
        fun validNames(): Stream<Arguments> =
            Stream.of(
                Arguments.of("2자", "가나", "가나"),
                Arguments.of("앞뒤 전각 공백을 뺀 2자", "\u3000다라\u3000", "다라"),
                Arguments.of("30자", "가".repeat(30), "가".repeat(30)),
                Arguments.of("이모지 30개", EMOJI.repeat(30), EMOJI.repeat(30)),
            )
    }
}
