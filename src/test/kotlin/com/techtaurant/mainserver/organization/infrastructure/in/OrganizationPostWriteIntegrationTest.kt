package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationFollowRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.jooq.DSLContext
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("조직 글 작성 통합 테스트")
class OrganizationPostWriteIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var organizationFollowRepository: OrganizationFollowRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var dsl: DSLContext

    @Test
    @DisplayName("멤버가 조직 글을 쓰면 글에 조직이 저장되고 카테고리는 작성자가 아닌 조직의 카테고리 목록에 나온다")
    fun createPost_member_listsCategoryUnderOrganizationOnly() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)

        // When
        val postId =
            createPost(
                member,
                organization.id,
                categoryPath = "java/spring",
            ).statusCode(HttpStatus.CREATED.value()).extractPostId()
        createPost(member, organization.id, categoryPath = "java").statusCode(HttpStatus.CREATED.value())

        // Then
        assertThat(dsl.select(POSTS.ORGANIZATION_ID).from(POSTS).where(POSTS.ID.eq(postId)).fetchOne(POSTS.ORGANIZATION_ID))
            .isEqualTo(organization.id)
        assertThat(dsl.fetchCount(CATEGORIES)).isEqualTo(2)
        searchCategories("/open-api/organizations/{ownerId}/categories", requireNotNull(organization.id))
            .body("data.path", contains("java", "java/spring"))
            .body("data.postCount", contains(2, 1))
        searchCategories("/open-api/users/{ownerId}/categories", requireNotNull(member.id))
            .body("data", empty<Any>())
    }

    @Test
    @DisplayName("조직 글의 카테고리를 바꾸면 조직 카테고리 목록에서 이전 카테고리가 빠지고 새 카테고리가 나온다")
    fun updatePost_organizationPostCategory_replacesListedCategory() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val postId = createPost(member, organization.id, categoryPath = "java").statusCode(HttpStatus.CREATED.value()).extractPostId()

        // When
        jwtTokenProvider.requestAs(member)
            .contentType(ContentType.JSON)
            .body(mapOf("categoryPath" to "kotlin"))
            .`when`()
            .patch("/api/posts/{postId}", postId)
            .then()
            .statusCode(HttpStatus.OK.value())

        // Then
        searchCategories("/open-api/organizations/{ownerId}/categories", requireNotNull(organization.id))
            .body("data.path", contains("kotlin"))
            .body("data.postCount", contains(1))
        searchCategories("/open-api/users/{ownerId}/categories", requireNotNull(member.id))
            .body("data", empty<Any>())
    }

    @Test
    @DisplayName("개인 글과 조직 글은 같은 경로면 한 카테고리를 함께 쓰고, 사용자 글을 그 카테고리로 거르면 개인 글만 나온다")
    fun getUserPosts_filteredBySharedCategory_excludesOrganizationPosts() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)
        createPost(member, organization.id, categoryPath = "java").statusCode(HttpStatus.CREATED.value())
        val personalPostId =
            createPost(member, organizationId = null, categoryPath = "java").statusCode(HttpStatus.CREATED.value()).extractPostId()
        val categoryId = dsl.select(CATEGORIES.ID).from(CATEGORIES).fetchOne(CATEGORIES.ID)

        // When & Then
        jwtTokenProvider.requestAs(null)
            .queryParam("categoryId", categoryId)
            .`when`()
            .get("/open-api/users/{userId}/posts", member.id)
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.content.id", contains(personalPostId.toString()))
    }

    @Test
    @DisplayName("조직 멤버가 아닌 사용자가 조직 글을 쓰면 403을 반환하고 글과 카테고리를 만들지 않는다")
    fun createPost_nonMember_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른 조직")
        val otherOrganizationMember = saveMember(otherOrganization, OrganizationRole.ADMIN)

        // When & Then
        createPost(otherOrganizationMember, organization.id, categoryPath = "java")
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        assertThat(dsl.fetchCount(POSTS)).isZero()
        assertThat(dsl.fetchCount(CATEGORIES)).isZero()
    }

    @Test
    @DisplayName("없는 조직에 글을 쓰면 404를 반환한다")
    fun createPost_missingOrganization_returnsNotFound() {
        // Given
        val writer = userRepository.saveTestUser()

        // When & Then
        createPost(writer, UUID.randomUUID(), categoryPath = null)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("조직 글을 발행하면 조직 팔로워와 작성자 팔로워에게 새 글 알림이 한 번씩 가고 조직을 팔로우한 작성자 본인은 받지 않는다")
    fun createPost_published_notifiesOrganizationAndAuthorFollowersOnce() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val organizationFollower = userRepository.saveTestUser()
        val authorFollower = userRepository.saveTestUser()
        val bothFollower = userRepository.saveTestUser()
        organizationFollowRepository.saveIfAbsent(OrganizationFollow(organization = organization, user = organizationFollower))
        organizationFollowRepository.saveIfAbsent(OrganizationFollow(organization = organization, user = member))
        organizationFollowRepository.saveIfAbsent(OrganizationFollow(organization = organization, user = bothFollower))
        userFollowRepository.save(UserFollow(follower = authorFollower, following = member))
        userFollowRepository.save(UserFollow(follower = bothFollower, following = member))

        // When
        val postId = createPost(member, organization.id, categoryPath = null).statusCode(HttpStatus.CREATED.value()).extractPostId()

        // Then
        getNotifications(organizationFollower)
            .body("data.content", hasSize<Any>(1))
            .body("data.content[0].type", equalTo("FOLLOWER_POST"))
            .body("data.content[0].arguments.targetId", contains(member.id.toString(), postId.toString()))
        getNotifications(authorFollower)
            .body("data.content", hasSize<Any>(1))
            .body("data.content[0].type", equalTo("FOLLOWER_POST"))
        getNotifications(bothFollower).body("data.content", hasSize<Any>(1))
        getNotifications(member).body("data.content", hasSize<Any>(0))
    }

    private fun saveMember(
        organization: Organization,
        role: OrganizationRole,
    ): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, user, role)
        return user
    }

    private fun createPost(
        writer: User,
        organizationId: UUID?,
        categoryPath: String?,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(writer)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to "조직 글", "content" to "본문", "categoryPath" to categoryPath, "organizationId" to organizationId))
            .`when`()
            .post("/api/posts")
            .then()

    private fun ValidatableResponse.extractPostId(): UUID = UUID.fromString(extract().path<String>("data.id"))

    private fun searchCategories(
        path: String,
        ownerId: UUID,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(null)
            .`when`()
            .get(path, ownerId)
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun getNotifications(recipient: User): ValidatableResponse =
        jwtTokenProvider.requestAs(recipient)
            .`when`()
            .get("/api/notifications")
            .then()
            .statusCode(HttpStatus.OK.value())
}
