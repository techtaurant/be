package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.ArgumentMatchers.anyList
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID
import java.util.stream.Stream

@DisplayName("조직 로고 통합 테스트")
class OrganizationLogoIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @BeforeEach
    fun stubS3() {
        doReturn(true).`when`(s3StorageService).exists(anyString())
        doReturn(UPLOAD_URL).`when`(s3StorageService).generatePresignedUploadUrl(anyString(), anyString(), anyLong(), anyLong())
        doReturn(DOWNLOAD_URL).`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("presign으로 받은 임시 첨부를 로고로 보내면 확정되어 조직 소유가 되고 조회 응답에 로고 URL이 나온다")
    fun updateOrganization_presignedLogo_confirmsAttachmentAndShowsLogoUrl() {
        // Given
        val (admin, organization) = saveOrganizationWithAdmin()
        val attachmentId = issueLogoAttachment(admin)

        // When
        patchOrganization(admin, organization, mapOf("logoAttachmentId" to attachmentId.toString()))
            .statusCode(HttpStatus.OK.value())

        // Then
        val attachment = findAttachment(attachmentId)
        assertThat(attachment.status).isEqualTo(AttachmentStatus.CONFIRMED)
        assertThat(attachment.referenceType).isEqualTo(AttachmentReferenceType.ORGANIZATION)
        assertThat(attachment.referenceId).isEqualTo(organization.id)
        assertThat(attachment.objectKey).startsWith("organizations/${organization.id}/")
        assertThat(findOrganization(organization).logoAttachmentId).isEqualTo(attachmentId)
        getOrganization(organization).body("data.logoUrl", equalTo(DOWNLOAD_URL))
    }

    @Test
    @DisplayName("새 로고로 바꾸면 이전 로고 첨부는 DB와 S3에서 지워지고 새 첨부가 남는다")
    fun updateOrganization_newLogo_deletesPreviousLogoAttachment() {
        // Given
        val (admin, organization) = saveOrganizationWithAdmin()
        val previousLogo = saveConfirmedLogo(organization)
        val newLogo = saveTmpLogo(admin)

        // When
        patchOrganization(admin, organization, logoRequest(newLogo)).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(attachmentRepository.existsById(previousLogo.id!!)).isFalse()
        assertThat(findAttachment(newLogo.id!!).status).isEqualTo(AttachmentStatus.CONFIRMED)
        assertThat(findOrganization(organization).logoAttachmentId).isEqualTo(newLogo.id)
        verify(s3StorageService).deleteObjects(listOf(previousLogo.objectKey))
    }

    @Test
    @DisplayName("logoAttachmentId에 빈 문자열을 보내면 로고를 지우고 첨부를 삭제한다")
    fun updateOrganization_emptyLogoAttachmentId_clearsLogo() {
        // Given
        val (admin, organization) = saveOrganizationWithAdmin()
        val previousLogo = saveConfirmedLogo(organization)

        // When
        patchOrganization(admin, organization, mapOf("logoAttachmentId" to "")).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(findOrganization(organization).logoAttachmentId).isNull()
        assertThat(attachmentRepository.existsById(previousLogo.id!!)).isFalse()
        verify(s3StorageService).deleteObjects(listOf(previousLogo.objectKey))
        getOrganization(organization).body("data.logoUrl", nullValue())
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("requestsWithoutLogoChange")
    @DisplayName("logoAttachmentId를 생략하거나 null로 보내면 로고와 첨부를 바꾸지 않는다")
    fun updateOrganization_withoutLogoChange_keepsLogo(
        caseName: String,
        body: Map<String, Any?>,
    ) {
        // Given
        val (admin, organization) = saveOrganizationWithAdmin()
        val logo = saveConfirmedLogo(organization)

        // When
        patchOrganization(admin, organization, body).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(findOrganization(organization).logoAttachmentId).isEqualTo(logo.id)
        assertThat(attachmentRepository.existsById(logo.id!!)).isTrue()
        verify(s3StorageService, never()).deleteObjects(anyList())
    }

    @Test
    @DisplayName("지금 쓰는 로고의 ID를 다시 보내면 첨부를 복사하거나 지우지 않는다")
    fun updateOrganization_sameLogoAttachmentId_changesNothing() {
        // Given
        val (admin, organization) = saveOrganizationWithAdmin()
        val logo = saveConfirmedLogo(organization)

        // When
        patchOrganization(admin, organization, logoRequest(logo)).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(findOrganization(organization).logoAttachmentId).isEqualTo(logo.id)
        assertThat(attachmentRepository.existsById(logo.id!!)).isTrue()
        verify(s3StorageService, never()).copyObject(anyString(), anyString())
        verify(s3StorageService, never()).deleteObjects(anyList())
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(RejectedLogo::class)
    @DisplayName("로고로 쓸 수 없는 첨부를 보내면 400을 반환하고 조직의 로고는 그대로다")
    fun updateOrganization_unusableAttachment_returnsBadRequest(rejectedLogo: RejectedLogo) {
        // Given
        val (admin, organization) = saveOrganizationWithAdmin(name = "우리조직")
        val currentLogo = saveConfirmedLogo(organization)
        val attachment =
            when (rejectedLogo) {
                RejectedLogo.OTHER_REFERENCE_TYPE -> saveTmpLogo(admin, AttachmentReferenceType.USER)
                RejectedLogo.OWNED_BY_OTHER_ORGANIZATION -> saveConfirmedLogo(saveOrganizationWithAdmin(name = "다른조직").organization)
                RejectedLogo.NOT_UPLOADED -> saveTmpLogo(admin)
            }
        if (rejectedLogo == RejectedLogo.NOT_UPLOADED) {
            doReturn(false).`when`(s3StorageService).exists(anyString())
        }
        val statusBeforeRequest = attachment.status

        // When & Then
        patchOrganization(admin, organization, logoRequest(attachment))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        assertThat(findOrganization(organization).logoAttachmentId).isEqualTo(currentLogo.id)
        assertThat(attachmentRepository.existsById(currentLogo.id!!)).isTrue()
        assertThat(findAttachment(attachment.id!!).referenceId).isNotEqualTo(organization.id)
        assertThat(findAttachment(attachment.id!!).status).isEqualTo(statusBeforeRequest)
        verify(s3StorageService, never()).copyObject(anyString(), anyString())
    }

    @Test
    @DisplayName("없는 첨부를 로고로 보내면 404를 반환하고 함께 보낸 이름 변경도 되돌아간다")
    fun updateOrganization_missingAttachment_returnsNotFoundAndRollsBackName() {
        // Given
        val (admin, organization) = saveOrganizationWithAdmin(name = "우리조직")
        val currentLogo = saveConfirmedLogo(organization)

        // When & Then
        patchOrganization(admin, organization, mapOf("name" to "새이름", "logoAttachmentId" to UUID.randomUUID().toString()))
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(DefaultStatus.NOT_FOUND.getCustomStatusCode()))
        assertThat(findOrganization(organization).name).isEqualTo("우리조직")
        assertThat(findOrganization(organization).logoAttachmentId).isEqualTo(currentLogo.id)
        assertThat(attachmentRepository.existsById(currentLogo.id!!)).isTrue()
    }

    @ParameterizedTest(name = "멤버 여부 {0}")
    @ValueSource(booleans = [true, false])
    @DisplayName("ADMIN이 아닌 사용자가 로고를 보내면 403을 반환하고 첨부는 확정되지 않는다")
    fun updateOrganization_nonAdminWithLogo_returnsForbidden(isMember: Boolean) {
        // Given
        val organization = saveOrganizationWithAdmin().organization
        val requester = userRepository.saveTestUser()
        if (isMember) {
            organizationMemberRepository.save(
                OrganizationMember(organization = organization, user = requester, role = OrganizationRole.MEMBER),
            )
        }
        val tmpLogo = saveTmpLogo(requester)

        // When & Then
        patchOrganization(requester, organization, logoRequest(tmpLogo))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_ADMIN_REQUIRED.getCustomStatusCode()))
        assertThat(findOrganization(organization).logoAttachmentId).isNull()
        assertThat(findAttachment(tmpLogo.id!!).status).isEqualTo(AttachmentStatus.TMP)
    }

    @Test
    @DisplayName("이름이 겹쳐 409가 되면 로고 첨부를 확정하지 않고 S3에도 복사하지 않는다")
    fun updateOrganization_nameConflictWithLogo_returnsConflictWithoutConfirmingLogo() {
        // Given
        val (admin, organization) = saveOrganizationWithAdmin(name = "우리조직")
        saveOrganizationWithAdmin(name = "겹치는이름")
        val tmpLogo = saveTmpLogo(admin)

        // When & Then
        patchOrganization(admin, organization, mapOf("name" to "겹치는이름", "logoAttachmentId" to tmpLogo.id.toString()))
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NAME_ALREADY_EXISTS.getCustomStatusCode()))
        assertThat(findAttachment(tmpLogo.id!!).status).isEqualTo(AttachmentStatus.TMP)
        verify(s3StorageService, never()).copyObject(anyString(), anyString())
    }

    private fun issueLogoAttachment(requester: User): UUID {
        val attachmentId =
            given()
                .contentType("application/json")
                .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessTokenOf(requester))
                .body(
                    mapOf(
                        "fileName" to "logo.png",
                        "contentType" to "image/png",
                        "fileSize" to 1024,
                        "referenceType" to AttachmentReferenceType.ORGANIZATION.name,
                    ),
                )
                .`when`()
                .post("/api/attachments/presigned-url")
                .then()
                .statusCode(HttpStatus.OK.value())
                .extract()
                .path<String>("data.attachmentId")
        return UUID.fromString(attachmentId)
    }

    private fun patchOrganization(
        requester: User,
        organization: Organization,
        body: Map<String, Any?>,
    ): ValidatableResponse =
        given()
            .contentType("application/json")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessTokenOf(requester))
            .body(body)
            .`when`()
            .patch("/api/organizations/{organizationId}", organization.id)
            .then()

    private fun getOrganization(organization: Organization): ValidatableResponse =
        given()
            .`when`()
            .get("/open-api/organizations/{organizationId}", organization.id)
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun logoRequest(logo: Attachment): Map<String, Any?> = mapOf("logoAttachmentId" to logo.id.toString())

    private fun accessTokenOf(user: User): String = jwtTokenProvider.createAccessToken(user.id!!, user.role)

    private fun findOrganization(organization: Organization): Organization =
        organizationRepository.findById(organization.id!!).orElseThrow()

    private fun findAttachment(attachmentId: UUID): Attachment = attachmentRepository.findAllById(listOf(attachmentId)).single()

    private fun saveTmpLogo(
        uploader: User,
        referenceType: AttachmentReferenceType = AttachmentReferenceType.ORGANIZATION,
    ): Attachment = attachmentRepository.saveTestAttachment(referenceType = referenceType, uploaderId = uploader.id)

    private fun saveConfirmedLogo(owner: Organization): Attachment {
        val logo =
            attachmentRepository.saveTestAttachment(
                referenceId = owner.id,
                objectKey = "organizations/${owner.id}/${UUID.randomUUID()}/logo.png",
                status = AttachmentStatus.CONFIRMED,
            )
        owner.logoAttachmentId = logo.id
        organizationRepository.save(owner)
        return logo
    }

    private fun saveOrganizationWithAdmin(name: String = "테크식당"): OrganizationWithAdmin {
        val admin = userRepository.saveTestUser()
        val organization = organizationRepository.save(Organization(name = name, description = null, logoAttachmentId = null))
        organizationMemberRepository.save(OrganizationMember(organization = organization, user = admin, role = OrganizationRole.ADMIN))
        return OrganizationWithAdmin(admin, organization)
    }

    private data class OrganizationWithAdmin(
        val admin: User,
        val organization: Organization,
    )

    enum class RejectedLogo {
        OTHER_REFERENCE_TYPE,
        OWNED_BY_OTHER_ORGANIZATION,
        NOT_UPLOADED,
    }

    companion object {
        private const val UPLOAD_URL = "https://s3.example.com/upload"
        private const val DOWNLOAD_URL = "https://s3.example.com/organization-logo"

        @JvmStatic
        fun requestsWithoutLogoChange(): Stream<Arguments> =
            Stream.of(
                Arguments.of("필드 생략", mapOf<String, Any?>("description" to "소개만 바꾼다")),
                Arguments.of("null", mapOf<String, Any?>("logoAttachmentId" to null)),
            )
    }
}
