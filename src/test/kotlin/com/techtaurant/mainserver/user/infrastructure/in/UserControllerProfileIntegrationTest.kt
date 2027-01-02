package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.application.UserWriteService
import com.techtaurant.mainserver.user.dto.UpdateUserRequest
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.hasItems
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@DisplayName("UserController profile 통합 테스트")
class UserControllerProfileIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var userWriteService: UserWriteService

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    private lateinit var testUser: User
    private lateinit var accessToken: String

    @BeforeEach
    fun setUpTestData() {
        userBanRepository.deleteAllInBatch()
        userFollowRepository.deleteAllInBatch()
        userRepository.deleteAllInBatch()
        attachmentRepository.deleteAllInBatch()

        testUser =
            userRepository.save(
                User(
                    name = "테스트사용자",
                    email = "test-${UUID.randomUUID()}@example.com",
                    provider = OAuthProvider.GOOGLE,
                    identifier = "test-id-${UUID.randomUUID()}",
                    role = UserRole.USER,
                    profileImageUrl = "https://example.com/default-profile.jpg",
                ),
            )
        accessToken = jwtTokenProvider.createAccessToken(testUser.id!!, testUser.role)
    }

    @Test
    @DisplayName("내 이름 수정이 성공하고 응답에 아이디와 소개가 그대로 담긴다")
    fun updateMe_name_success() {
        // given
        userRepository.save(
            testUser.apply {
                handle = "hana.dev"
                bio = "백엔드 개발자입니다"
            },
        )

        // when
        given()
            .contentType("application/json")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
            .body(UpdateUserRequest(name = "새이름"))
            .`when`()
            .patch("/api/users/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.name", equalTo("새이름"))
            .body("data.handle", equalTo("hana.dev"))
            .body("data.bio", equalTo("백엔드 개발자입니다"))
            .body("data.profileImageUrl", equalTo("https://example.com/default-profile.jpg"))

        // then
        given()
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
            .`when`()
            .get("/api/users/me")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.name", equalTo("새이름"))
    }

    @Test
    @DisplayName("지원하지 않는 언어로 중복 닉네임 수정을 요청하면 409와 영어 중복 닉네임 에러를 반환한다")
    fun updateMe_duplicateName_returnsConflictResponse() {
        // given
        userRepository.save(
            User(
                name = "중복닉네임",
                email = "duplicate-${UUID.randomUUID()}@example.com",
                provider = OAuthProvider.GOOGLE,
                identifier = "duplicate-id-${UUID.randomUUID()}",
                role = UserRole.USER,
                profileImageUrl = "https://example.com/duplicate-profile.jpg",
            ),
        )

        // when & then
        given()
            .contentType("application/json")
            .header(HttpHeaders.ACCEPT_LANGUAGE, "fr-FR")
            .cookie(JwtConstants.ACCESS_TOKEN_COOKIE, accessToken)
            .body(UpdateUserRequest(name = "중복닉네임"))
            .`when`()
            .patch("/api/users/me")
            .then()
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(UserStatus.USER_NAME_ALREADY_EXISTS.getCustomStatusCode()))
            .body("message", equalTo("This nickname is already in use"))
    }

    @Test
    @DisplayName("인증 없이 내 프로필을 조회하면 Accept-Language의 언어로 인증 필요 메시지를 반환한다")
    fun getMyProfile_withoutAuthentication_returnsMessageInRequestedLanguage() {
        // when & then
        given()
            .header(HttpHeaders.ACCEPT_LANGUAGE, "ja-JP")
            .`when`()
            .get("/api/users/me")
            .then()
            .statusCode(HttpStatus.UNAUTHORIZED.value())
            .body("status", equalTo(JwtStatus.AUTHENTICATION_REQUIRED.getCustomStatusCode()))
            .body("message", equalTo("認証が必要です"))
    }

    @Test
    @DisplayName("줄바꿈이 든 소개를 저장한 뒤 이름만 바꾸면 소개가 남고, 빈 소개를 보내면 소개가 지워진다")
    fun updateMe_bioSavedThenOmittedThenEmpty_keepsThenClearsBio() {
        // Given
        val bio = "DB와 로그를 봅니다\n\n주말에는 글을 씁니다"

        // When
        val bioAfterSave = updateMe(UpdateUserRequest(bio = "  $bio\n")).bio
        val bioAfterRename = updateMe(UpdateUserRequest(name = "새이름")).bio
        val bioAfterClear = updateMe(UpdateUserRequest(bio = "")).bio

        // Then
        assertAll(
            { assertThat(bioAfterSave).isEqualTo(bio) },
            { assertThat(bioAfterRename).isEqualTo(bio) },
            { assertThat(bioAfterClear).isNull() },
        )
    }

    @Test
    @DisplayName("공백뿐인 소개를 보내면 소개가 지워진다")
    fun updateMe_blankBio_clearsBio() {
        // Given
        saveTestUserWith(bio = "기존 소개")

        // When
        val updatedUser = updateMe(UpdateUserRequest(bio = " \n "))

        // Then
        assertThat(updatedUser.bio).isNull()
    }

    @Test
    @DisplayName("이모지 30개인 이름과 이모지 160개인 소개는 앞뒤 공백을 빼고 저장된다")
    fun updateMe_longestEmojiNameAndBio_savesTrimmedNameAndBio() {
        // Given
        val longestName = "😀".repeat(30)
        val longestBio = "😀".repeat(160)

        // When
        val updatedUser = updateMe(UpdateUserRequest(name = " $longestName ", bio = " $longestBio "))

        // Then
        assertAll(
            { assertThat(updatedUser.name).isEqualTo(longestName) },
            { assertThat(updatedUser.bio).isEqualTo(longestBio) },
        )
    }

    @Test
    @DisplayName("앞뒤 공백을 뺀 소개가 161자면 400을 받고 이름과 소개가 모두 그대로다")
    fun updateMe_bioLongerThanLimit_returnsBadRequestAndChangesNothing() {
        // Given
        saveTestUserWith(bio = "기존 소개")

        // When
        val response = patchMe(UpdateUserRequest(name = "새이름", bio = " ${"가".repeat(161)} "))

        // Then
        response.statusCode(HttpStatus.BAD_REQUEST.value()).body("status", equalTo(BAD_REQUEST_STATUS))
        val unchangedUser = findTestUser()
        assertAll(
            { assertThat(unchangedUser.name).isEqualTo("테스트사용자") },
            { assertThat(unchangedUser.bio).isEqualTo("기존 소개") },
        )
    }

    @ParameterizedTest(name = "지금 이름이 {0}자")
    @ValueSource(ints = [6, 40])
    @DisplayName("이름을 31자로 바꾸면 지금 이름의 길이와 관계없이 400을 받고 이름이 그대로다")
    fun updateMe_nameLongerThanLimit_returnsBadRequestAndKeepsName(currentNameLength: Int) {
        // Given
        val currentName = "가".repeat(currentNameLength)
        saveTestUserWith(name = currentName)

        // When
        val response = patchMe(UpdateUserRequest(name = "나".repeat(31)))

        // Then
        response.statusCode(HttpStatus.BAD_REQUEST.value()).body("status", equalTo(BAD_REQUEST_STATUS))
        assertThat(findTestUser().name).isEqualTo(currentName)
    }

    @ParameterizedTest(name = "저장된 이름의 앞뒤=[{0}], 보낸 이름의 앞뒤=[{1}] (null은 생략)")
    @CsvSource("'',", "'',''", "' ',''", "'',' '")
    @DisplayName("이름이 40자인 사람이 이름을 생략하거나 지금 이름을 그대로 보내면 이름은 그대로이고 소개와 사진만 바뀐다")
    fun updateMe_longNameOmittedOrUnchanged_updatesOnlyBioAndProfileImage(
        storedNamePadding: String,
        sentNamePadding: String?,
    ) {
        // Given
        doReturn("https://cdn.example.com/profile.png").`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
        val longName = "가".repeat(40)
        val storedName = storedNamePadding + longName + storedNamePadding
        saveTestUserWith(name = storedName, bio = "기존 소개")
        val newProfileImageId = saveProfileImage()

        // When
        val updatedUser =
            updateMe(
                UpdateUserRequest(
                    name = sentNamePadding?.let { it + longName + it },
                    bio = "새 소개",
                    serviceProfileImageAttachmentId = newProfileImageId.toString(),
                ),
            )

        // Then
        assertAll(
            { assertThat(updatedUser.name).isEqualTo(storedName) },
            { assertThat(updatedUser.bio).isEqualTo("새 소개") },
            { assertThat(updatedUser.serviceProfileImageAttachmentId).isEqualTo(newProfileImageId) },
        )
    }

    @Test
    @DisplayName("다른 사람이 쓰는 이름을 새 소개, 새 사진과 함께 보내면 409와 1009를 받고 소개와 사진도 그대로다")
    fun updateMe_nameTakenByAnotherUser_keepsBioAndProfileImage() {
        // Given
        userRepository.saveTestUser(name = "중복닉네임")
        val currentProfileImageId = saveProfileImage()
        saveTestUserWith(bio = "기존 소개", profileImageId = currentProfileImageId)
        val newProfileImageId = saveProfileImage()

        // When
        val response =
            patchMe(
                UpdateUserRequest(
                    name = "중복닉네임",
                    bio = "새 소개",
                    serviceProfileImageAttachmentId = newProfileImageId.toString(),
                ),
            )

        // Then
        response.statusCode(HttpStatus.CONFLICT.value()).body("status", equalTo(USER_NAME_ALREADY_EXISTS_STATUS))
        val unchangedUser = findTestUser()
        assertAll(
            { assertThat(unchangedUser.name).isEqualTo("테스트사용자") },
            { assertThat(unchangedUser.bio).isEqualTo("기존 소개") },
            { assertThat(unchangedUser.serviceProfileImageAttachmentId).isEqualTo(currentProfileImageId) },
            { assertThat(attachmentRepository.existsById(currentProfileImageId)).isTrue() },
        )
    }

    @Test
    @DisplayName("이름을 바꾸는 요청과 소개를 바꾸는 요청이 겹쳐도 두 값이 모두 남는다")
    fun updateMe_nameAndBioChangedByOverlappingRequests_keepsBothChanges() {
        // Given
        saveTestUserWith(bio = "기존 소개")

        // When
        val bioRequest =
            TransactionTemplate(transactionManager).execute {
                // 이름을 바꾼 요청이 아직 커밋하지 않은 순간에 소개를 바꾸는 요청이 끼어들게 한다.
                userWriteService.updateMe(testUser.id!!, UpdateUserRequest(name = "새이름"))
                CompletableFuture
                    .supplyAsync { patchMe(UpdateUserRequest(bio = "새 소개")).extract().statusCode() }
                    .also { awaitRequestWaitingForThisTransaction() }
            }

        // Then
        assertThat(bioRequest).succeedsWithin(10, TimeUnit.SECONDS).isEqualTo(HttpStatus.OK.value())
        val updatedUser = findTestUser()
        assertAll(
            { assertThat(updatedUser.name).isEqualTo("새이름") },
            { assertThat(updatedUser.bio).isEqualTo("새 소개") },
        )
    }

    @Test
    @DisplayName("아이디의 앞뒤 공백을 빼고 소문자로 바꿔 저장한다")
    fun updateMe_handleWithSpacesAndCapitals_savesTrimmedLowercaseHandle() {
        // When
        val updatedUser = updateMe(UpdateUserRequest(handle = " Hana_Kim "))

        // Then
        assertThat(updatedUser.handle).isEqualTo("hana_kim")
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(
        strings = [
            "", "ab", "abcdefghijklmnopqrstuvwxyz01234", "a b", "하나", "hana.", ".hana",
            // U+0130은 소문자로 바꾸면 영문 i 뒤에 점 글자(U+0307)가 남는다.
            "h\u0130na",
            "admin", "Admin", "administrator", "buzzet", "techtaurant", "official", "support", "system", "everyone", "here",
        ],
    )
    @DisplayName("형식에 맞지 않거나 예약된 아이디를 보내면 400을 받고 아이디가 그대로다")
    fun updateMe_invalidOrReservedHandle_returnsBadRequestAndKeepsHandle(invalidHandle: String) {
        // Given
        saveTestUserWith(handle = "hana.dev")

        // When
        val response = patchMe(UpdateUserRequest(handle = invalidHandle))

        // Then
        response.statusCode(HttpStatus.BAD_REQUEST.value()).body("status", equalTo(BAD_REQUEST_STATUS))
        assertThat(findTestUser().handle).isEqualTo("hana.dev")
    }

    @Test
    @DisplayName("다른 사람이 쓰는 아이디를 새 이름, 소개, 사진과 함께 보내면 409와 1011을 받고 아무것도 바뀌지 않는다")
    fun updateMe_handleTakenByAnotherUser_changesNothing() {
        // Given
        userRepository.saveTestUser(handle = "minji")
        val currentProfileImageId = saveProfileImage()
        saveTestUserWith(bio = "기존 소개", profileImageId = currentProfileImageId, handle = "hana.dev")
        val newProfileImageId = saveProfileImage()

        // When
        val response =
            patchMe(
                UpdateUserRequest(
                    name = "새이름",
                    bio = "새 소개",
                    handle = "minji",
                    serviceProfileImageAttachmentId = newProfileImageId.toString(),
                ),
            )

        // Then
        response.statusCode(HttpStatus.CONFLICT.value()).body("status", equalTo(USER_HANDLE_ALREADY_EXISTS_STATUS))
        val unchangedUser = findTestUser()
        assertAll(
            { assertThat(unchangedUser.handle).isEqualTo("hana.dev") },
            { assertThat(unchangedUser.name).isEqualTo("테스트사용자") },
            { assertThat(unchangedUser.bio).isEqualTo("기존 소개") },
            { assertThat(unchangedUser.serviceProfileImageAttachmentId).isEqualTo(currentProfileImageId) },
            { assertThat(attachmentRepository.existsById(currentProfileImageId)).isTrue() },
        )
    }

    @Test
    @DisplayName("다른 사람이 쓰는 이름을 쓸 수 있는 새 아이디와 함께 보내면 409와 1009를 받고 아이디도 그대로다")
    fun updateMe_nameTakenWithAvailableHandle_returnsNameConflictAndKeepsHandle() {
        // Given
        userRepository.saveTestUser(name = "중복닉네임")
        saveTestUserWith(handle = "hana.dev")

        // When
        val response = patchMe(UpdateUserRequest(name = "중복닉네임", handle = "hana_kim"))

        // Then
        response.statusCode(HttpStatus.CONFLICT.value()).body("status", equalTo(USER_NAME_ALREADY_EXISTS_STATUS))
        val unchangedUser = findTestUser()
        assertAll(
            { assertThat(unchangedUser.name).isEqualTo("테스트사용자") },
            { assertThat(unchangedUser.handle).isEqualTo("hana.dev") },
        )
    }

    @ParameterizedTest
    @ValueSource(strings = ["hana.dev", "admin"])
    @DisplayName("지금 아이디를 그대로 보내면 예약된 아이디라도 받고 함께 보낸 소개를 저장한다")
    fun updateMe_currentHandle_keepsHandleAndSavesBio(currentHandle: String) {
        // Given
        saveTestUserWith(handle = currentHandle)

        // When
        val updatedUser = updateMe(UpdateUserRequest(bio = "새 소개", handle = currentHandle))

        // Then
        assertAll(
            { assertThat(updatedUser.handle).isEqualTo(currentHandle) },
            { assertThat(updatedUser.bio).isEqualTo("새 소개") },
        )
    }

    @Test
    @DisplayName("한 사람이 아이디를 바꾸면 놓은 아이디를 다른 사람이 바로 쓸 수 있다")
    fun updateMe_handleReleasedByAnotherUser_savesHandle() {
        // Given
        val otherUser = userRepository.saveTestUser()
        saveTestUserWith(handle = "hana.dev")
        updateMe(UpdateUserRequest(handle = "hana_kim"))

        // When
        val response = patchMe(UpdateUserRequest(handle = "hana.dev"), requester = otherUser)

        // Then
        response.statusCode(HttpStatus.OK.value()).body("data.handle", equalTo("hana.dev"))
        assertThat(findTestUser().handle).isEqualTo("hana_kim")
    }

    @Test
    @DisplayName("두 사람이 같은 아이디를 동시에 보내면 한 사람만 받고 다른 사람은 409와 1011을 받는다")
    fun updateMe_sameHandleRequestedByTwoUsersAtOnce_onlyOneReceivesHandle() {
        // Given
        val otherUser = userRepository.saveTestUser(handle = "minji")

        // When
        val otherUserRequest =
            TransactionTemplate(transactionManager).execute {
                // 아이디를 바꾼 요청이 아직 커밋하지 않아 조회로는 겹침을 알 수 없는 순간에 다른 사람의 요청이 끼어들게 한다.
                userWriteService.updateMe(testUser.id!!, UpdateUserRequest(handle = "hana.dev"))
                CompletableFuture
                    .supplyAsync { patchMe(UpdateUserRequest(handle = "hana.dev"), requester = otherUser) }
                    .also { awaitRequestWaitingForThisTransaction() }
            }!!

        // Then
        otherUserRequest.get(10, TimeUnit.SECONDS)
            .statusCode(HttpStatus.CONFLICT.value())
            .body("status", equalTo(USER_HANDLE_ALREADY_EXISTS_STATUS))
        assertAll(
            { assertThat(findTestUser().handle).isEqualTo("hana.dev") },
            { assertThat(userRepository.findById(otherUser.id!!).orElseThrow().handle).isEqualTo("minji") },
        )
    }

    @Test
    @DisplayName("내 정보 수정 API 문서의 409 예시에 이름과 아이디가 겹친 오류가 모두 있다")
    fun apiDocs_updateMe_documentsNameAndHandleConflicts() {
        given()
            .get("/v3/api-docs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .rootPath("paths.'/api/users/me'.patch.responses.'409'.content.'application/json'")
            .body(
                "examples.collect { it.value.value.status }",
                hasItems(USER_NAME_ALREADY_EXISTS_STATUS, USER_HANDLE_ALREADY_EXISTS_STATUS),
            )
    }

    private fun awaitRequestWaitingForThisTransaction() {
        await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until {
            jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid)))",
                Boolean::class.java,
            )
        }
    }

    private fun patchMe(
        request: UpdateUserRequest,
        requester: User = testUser,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester).contentType("application/json").body(request).patch("/api/users/me").then()

    private fun updateMe(request: UpdateUserRequest): User {
        val response = patchMe(request).statusCode(HttpStatus.OK.value())
        val updatedUser = findTestUser()
        response
            .body("data.name", equalTo(updatedUser.name))
            .body("data.handle", equalTo(updatedUser.handle))
            .body("data", hasEntry("bio", updatedUser.bio))
        return updatedUser
    }

    private fun findTestUser(): User = userRepository.findById(testUser.id!!).orElseThrow()

    private fun saveTestUserWith(
        name: String = testUser.name,
        bio: String? = null,
        profileImageId: UUID? = null,
        handle: String? = testUser.handle,
    ) {
        testUser.name = name
        testUser.bio = bio
        testUser.serviceProfileImageAttachmentId = profileImageId
        testUser.handle = handle
        userRepository.save(testUser)
    }

    private fun saveProfileImage(): UUID =
        attachmentRepository.saveTestAttachment(testUser.id, AttachmentReferenceType.USER, status = AttachmentStatus.CONFIRMED).id!!

    companion object {
        private const val BAD_REQUEST_STATUS = 400
        private const val USER_NAME_ALREADY_EXISTS_STATUS = 1009
        private const val USER_HANDLE_ALREADY_EXISTS_STATUS = 1011
    }
}
