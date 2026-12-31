package com.techtaurant.mainserver.user.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

private const val USER_NOT_FOUND_STATUS = 1002
private const val UPLOADED_IMAGE_URL = "https://cdn.example.com/users/uploaded-profile.png"

@DisplayName("공개 프로필 조회 통합 테스트")
class UserProfileReadIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @Test
    @DisplayName("로그인하지 않아도 아이디, 소개, 팔로워 수를 읽고, 나와의 관계는 모두 false다")
    fun getUserProfile_anonymous_returnsProfileWithoutRelation() {
        // Given
        val user = userRepository.save(userRepository.saveTestUser(handle = "hana.dev").apply { bio = "DB와 로그를 봅니다" })
        val followers = List(2) { userRepository.saveTestUser() }
        followers.forEach { userFollowRepository.save(UserFollow(follower = it, following = user)) }
        userFollowRepository.save(UserFollow(follower = user, following = followers.first()))
        userBanRepository.save(UserBan(user = userRepository.saveTestUser(), bannedUser = user))

        // When & Then
        getUserProfile(user.id!!)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", equalTo(user.id.toString()))
            .body("data.name", equalTo(user.name))
            .body("data.handle", equalTo("hana.dev"))
            .body("data.bio", equalTo("DB와 로그를 봅니다"))
            .body("data.followerCount", equalTo(2))
            .body("data.isOwnUser", equalTo(false))
            .body("data.isFollowing", equalTo(false))
            .body("data.isBanned", equalTo(false))
    }

    @Test
    @DisplayName("공개 프로필에서 에이전트와 사람을 구별하고 운영자 ID는 공개하지 않는다")
    fun getUserProfile_agentAndHuman_returnsAgentFlag() {
        // Given
        val operator = userRepository.saveTestUser()
        val agent = userRepository.saveTestAgent(jdbc, operator)

        // When
        val agentProfile = readProfile(agent)
        val humanProfile = readProfile(operator)

        // Then
        assertAll(
            { assertThat(agentProfile).doesNotContainKey("operatorUserId").containsEntry("isAgent", true) },
            { assertThat(humanProfile).doesNotContainKey("operatorUserId").containsEntry("isAgent", false) },
        )
    }

    @Test
    @DisplayName("사진과 소개가 없는 사람의 프로필에도 정해진 필드 12개가 모두 있고 다른 필드는 없다")
    fun getUserProfile_withoutImageAndBio_returnsExactlyTwelveFields() {
        // Given
        val user = userRepository.saveTestUser(profileImageUrl = "")

        // When
        val profile = readProfile(user)

        // Then
        assertThat(profile).containsOnlyKeys(
            "id",
            "name",
            "handle",
            "bio",
            "profileImageUrl",
            "followerCount",
            "personalPostCount",
            "organizationPostCount",
            "isAgent",
            "isOwnUser",
            "isFollowing",
            "isBanned",
        )
        assertThat(profile["bio"]).isNull()
    }

    @Test
    @DisplayName("로그인하면 내가 팔로우한 사람, 내가 차단한 사람, 나를 구별하고, 상대가 나를 팔로우하거나 차단한 것은 알려 주지 않는다")
    fun getUserProfile_loggedIn_returnsOnlyRelationFromViewer() {
        // Given
        val viewer = userRepository.saveTestUser()
        val followedUser = userRepository.saveTestUser()
        val bannedUser = userRepository.saveTestUser()
        val userFollowingAndBanningViewer = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(follower = viewer, following = followedUser))
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        userFollowRepository.save(UserFollow(follower = userFollowingAndBanningViewer, following = viewer))
        userBanRepository.save(UserBan(user = userFollowingAndBanningViewer, bannedUser = viewer))

        // When
        val followedUserRelations = readTrueRelations(followedUser, viewer)
        val bannedUserRelations = readTrueRelations(bannedUser, viewer)
        val ownRelations = readTrueRelations(viewer, viewer)
        val reverseRelations = readTrueRelations(userFollowingAndBanningViewer, viewer)

        // Then
        assertAll(
            { assertThat(followedUserRelations).containsExactly("isFollowing") },
            { assertThat(bannedUserRelations).containsExactly("isBanned") },
            { assertThat(ownRelations).containsExactly("isOwnUser") },
            { assertThat(reverseRelations).isEmpty() },
        )
    }

    @Test
    @DisplayName("없는 사용자의 프로필을 조회하면 404와 1002를 받는다")
    fun getUserProfile_unknownUser_returnsUserNotFound() {
        // When & Then
        getUserProfile(UUID.randomUUID())
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(USER_NOT_FOUND_STATUS))
    }

    @Test
    @DisplayName("사진이 없는 사람은 null을, 사진을 올린 사람은 올린 사진의 주소를 준다")
    fun getUserProfile_withoutOrWithUploadedImage_returnsNullOrUploadedImageUrl() {
        // Given
        doReturn(UPLOADED_IMAGE_URL).`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
        val noImageUser = userRepository.saveTestUser(profileImageUrl = "")
        val uploadedImageUser = saveUserWithUploadedImage()

        // When
        val profileImageUrls = listOf(noImageUser, uploadedImageUser).map { readProfile(it)["profileImageUrl"] }

        // Then
        assertThat(profileImageUrls).containsExactly(null, UPLOADED_IMAGE_URL)
    }

    @Test
    @DisplayName("API 문서에 getUserProfile이 있고, 404 예시에 사용자를 찾을 수 없다는 오류가 있다")
    fun apiDocs_getUserProfile_documentsUserNotFound() {
        // When
        val apiDocs = given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString()

        // Then
        val operation = jacksonObjectMapper().readTree(apiDocs).path("paths").path("/open-api/users/{userId}").path("get")
        val notFoundExamples = operation.path("responses").path("404").path("content").path("application/json").path("examples")
        assertThat(operation.path("operationId").asText()).isEqualTo("getUserProfile")
        assertThat(notFoundExamples.map { it.path("value").path("status").asInt() }).contains(USER_NOT_FOUND_STATUS)
    }

    private fun getUserProfile(
        userId: UUID,
        viewer: User? = null,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).get("/open-api/users/{userId}", userId).then()

    private fun readProfile(
        user: User,
        viewer: User? = null,
    ): Map<String, Any?> = getUserProfile(user.id!!, viewer).statusCode(HttpStatus.OK.value()).extract().path("data")

    private fun readTrueRelations(
        user: User,
        viewer: User,
    ): Set<String> = readProfile(user, viewer).filterValues { it == true }.keys

    private fun saveUserWithUploadedImage(): User {
        val user = userRepository.saveTestUser()
        val attachment = attachmentRepository.saveTestAttachment(user.id, AttachmentReferenceType.USER, status = AttachmentStatus.CONFIRMED)
        return userRepository.save(user.apply { serviceProfileImageAttachmentId = attachment.id })
    }
}
