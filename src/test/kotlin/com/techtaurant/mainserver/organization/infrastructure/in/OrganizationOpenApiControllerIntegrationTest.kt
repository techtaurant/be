package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationMember
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.saveTestOrganizationCategory
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtConstants
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.jooq.DSLContext
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("OrganizationOpenApiController 통합 테스트")
class OrganizationOpenApiControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var dsl: DSLContext

    @Test
    @DisplayName("비로그인 사용자는 조직 프로필과 멤버 수를 보고 viewerRole은 null이다")
    fun getOrganization_anonymous_returnsProfileWithNullViewerRole() {
        // Given
        val organization = saveOrganizationWithMembers(name = "테크식당", description = "기술 이야기", admins = 1, members = 2)

        // When & Then
        getOrganization(organization.id!!, viewer = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", equalTo(organization.id.toString()))
            .body("data.name", equalTo("테크식당"))
            .body("data.description", equalTo("기술 이야기"))
            .body("data.logoUrl", nullValue())
            .body("data.postCount", equalTo(0))
            .body("data.memberCount", equalTo(3))
            .body("data.viewerRole", nullValue())
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(OrganizationRole::class)
    @DisplayName("멤버가 조직을 조회하면 조직 안의 자기 역할을 viewerRole로 받는다")
    fun getOrganization_member_returnsViewerRole(viewerRole: OrganizationRole) {
        // Given
        val viewer = saveUser()
        val organization = saveOrganization("테크식당")
        organizationMemberRepository.save(OrganizationMember(organization = organization, user = viewer, role = viewerRole))

        // When & Then
        getOrganization(organization.id!!, viewer = viewer)
            .statusCode(HttpStatus.OK.value())
            .body("data.viewerRole", equalTo(viewerRole.name))
            .body("data.memberCount", equalTo(1))
    }

    @Test
    @DisplayName("멤버가 아닌 로그인 사용자의 viewerRole은 null이다")
    fun getOrganization_nonMember_returnsNullViewerRole() {
        // Given
        val outsider = saveUser()
        val organization = saveOrganizationWithMembers(name = "테크식당", description = null, admins = 1, members = 0)

        // When & Then
        getOrganization(organization.id!!, viewer = outsider)
            .statusCode(HttpStatus.OK.value())
            .body("data.viewerRole", nullValue())
            .body("data.memberCount", equalTo(1))
    }

    @Test
    @DisplayName("소개가 없는 조직은 description이 null이다")
    fun getOrganization_withoutDescription_returnsNullDescription() {
        // Given
        val organization = saveOrganization("테크식당")

        // When & Then
        getOrganization(organization.id!!, viewer = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.description", nullValue())
            .body("data.memberCount", equalTo(0))
    }

    @Test
    @DisplayName("없는 조직을 조회하면 404를 반환한다")
    fun getOrganization_missingOrganization_returnsNotFound() {
        // When & Then
        getOrganization(UUID.randomUUID(), viewer = null)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("글쓴이가 조직을 조회하면 카테고리가 없는 글과 본인의 비공개 글까지 센 postCount를 받는다")
    fun getOrganization_author_countsVisiblePostsIncludingUncategorized() {
        // Given
        val author = saveUser()
        val organizationId = requireNotNull(saveOrganization("테크식당").id)
        val categoryId = dsl.saveTestOrganizationCategory(organizationId, "java")
        val category =
            Category(
                user = null,
                name = "java",
                path = "java",
                depth = 1,
                organizationId = organizationId,
            ).apply { id = categoryId }
        savePost(author, organizationId, category)
        savePost(author, organizationId, category, PostStatusEnum.PRIVATE)
        savePost(author, organizationId, category = null)

        // When & Then
        getOrganization(organizationId, viewer = author)
            .statusCode(HttpStatus.OK.value())
            .body("data.postCount", equalTo(3))
    }

    private fun savePost(
        author: User,
        organizationId: UUID,
        category: Category?,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
    ) {
        postRepository.save(
            Post(title = "제목", content = "본문", author = author, category = category, status = status, organizationId = organizationId),
        )
    }

    private fun getOrganization(
        organizationId: UUID,
        viewer: User?,
    ): ValidatableResponse {
        val request =
            if (viewer == null) {
                given()
            } else {
                given().cookie(JwtConstants.ACCESS_TOKEN_COOKIE, jwtTokenProvider.createAccessToken(viewer.id!!, viewer.role))
            }
        return request
            .`when`()
            .get("/open-api/organizations/{organizationId}", organizationId)
            .then()
    }

    private fun saveOrganizationWithMembers(
        name: String,
        description: String?,
        admins: Int,
        members: Int,
    ): Organization {
        val organization = saveOrganization(name, description)
        repeat(admins) {
            organizationMemberRepository.save(
                OrganizationMember(organization = organization, user = saveUser(), role = OrganizationRole.ADMIN),
            )
        }
        repeat(members) {
            organizationMemberRepository.save(
                OrganizationMember(organization = organization, user = saveUser(), role = OrganizationRole.MEMBER),
            )
        }
        return organization
    }

    private fun saveOrganization(
        name: String,
        description: String? = null,
    ): Organization = organizationRepository.save(Organization(name = name, description = description, logoAttachmentId = null))

    private fun saveUser(): User =
        userRepository.save(
            User(
                name = "사용자-${UUID.randomUUID()}",
                email = "user-${UUID.randomUUID()}@example.com",
                provider = OAuthProvider.GOOGLE,
                identifier = "user-id-${UUID.randomUUID()}",
                role = UserRole.USER,
                profileImageUrl = "https://example.com/profile.jpg",
            ),
        )
}
