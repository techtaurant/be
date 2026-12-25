package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.jooq.DSLContext
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("조직 글 수정·삭제 권한 통합 테스트")
class OrganizationPostPermissionIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var dsl: DSLContext

    @Test
    @DisplayName("관리자가 다른 멤버의 조직 글을 지우면 글이 삭제되고 작성자에게 관리자 삭제 알림이 간다")
    fun deletePost_adminDeletesOthersPost_deletesAndNotifiesAuthor() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val author = saveMember(organization, OrganizationRole.MEMBER)
        val postId = createPost(author, organization.id)

        // When
        deletePost(admin, postId).statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(dsl.fetchCount(POSTS, POSTS.ID.eq(postId))).isZero()
        getNotifications(author)
            .body("data.content", hasSize<Any>(1))
            .body("data.content[0].type", equalTo("CONTENT_DELETED_BY_ADMIN"))
            .body(
                "data.content[0].arguments.targetId",
                containsInAnyOrder(admin.id.toString(), organization.id.toString(), postId.toString()),
            )
        getNotifications(admin).body("data.content", hasSize<Any>(0))
    }

    @Test
    @DisplayName("일반 멤버가 다른 멤버의 조직 글을 지우면 403을 반환하고 글을 남긴다")
    fun deletePost_memberDeletesOthersPost_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val author = saveMember(organization, OrganizationRole.MEMBER)
        val postId = createPost(author, organization.id)

        // When & Then
        deletePost(member, postId)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(PostStatus.CANNOT_MODIFY_OTHERS_POST.getCustomStatusCode()))
        assertThat(dsl.fetchCount(POSTS, POSTS.ID.eq(postId))).isOne()
    }

    @Test
    @DisplayName("멤버가 자기 조직 글을 지우면 삭제되고 관리자 삭제 알림은 만들지 않는다")
    fun deletePost_authorDeletesOwnPost_deletesWithoutNotification() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = saveMember(organization, OrganizationRole.ADMIN)
        val postId = createPost(author, organization.id)

        // When
        deletePost(author, postId).statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(dsl.fetchCount(POSTS, POSTS.ID.eq(postId))).isZero()
        getNotifications(author).body("data.content", hasSize<Any>(0))
    }

    @Test
    @DisplayName("관리자도 다른 멤버의 조직 글은 고칠 수 없다")
    fun updatePost_adminUpdatesOthersPost_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val author = saveMember(organization, OrganizationRole.MEMBER)
        val postId = createPost(author, organization.id)

        // When & Then
        updatePostTitle(admin, postId)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(PostStatus.CANNOT_MODIFY_OTHERS_POST.getCustomStatusCode()))
    }

    @Test
    @DisplayName("조직을 떠난 작성자는 그 조직 글을 고치거나 지울 수 없다")
    fun updateAndDeletePost_formerMemberAuthor_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = saveMember(organization, OrganizationRole.MEMBER)
        val postId = createPost(author, organization.id)
        organizationMemberRepository.deleteByOrganizationIdAndUserId(requireNotNull(organization.id), requireNotNull(author.id))

        // When & Then
        updatePostTitle(author, postId)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        deletePost(author, postId)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        assertThat(dsl.fetchCount(POSTS, POSTS.ID.eq(postId))).isOne()
    }

    @Test
    @DisplayName("글 상세와 목록은 보는 사람 기준 canEdit, canDelete를 내려 준다")
    fun getPost_returnsViewerPermissionFlags() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val author = saveMember(organization, OrganizationRole.MEMBER)
        val postId = createPost(author, organization.id)

        // When & Then
        assertPermissionFlags(author, postId, canEdit = true, canDelete = true)
        assertPermissionFlags(admin, postId, canEdit = false, canDelete = true)
        assertPermissionFlags(member, postId, canEdit = false, canDelete = false)
        assertPermissionFlags(null, postId, canEdit = false, canDelete = false)
    }

    private fun assertPermissionFlags(
        viewer: User?,
        postId: UUID,
        canEdit: Boolean,
        canDelete: Boolean,
    ) {
        jwtTokenProvider.requestAs(viewer)
            .`when`()
            .get("/open-api/posts/{postId}", postId)
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.canEdit", equalTo(canEdit))
            .body("data.canDelete", equalTo(canDelete))
        jwtTokenProvider.requestAs(viewer)
            .`when`()
            .get("/open-api/posts")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.content.id", contains(postId.toString()))
            .body("data.content[0].canEdit", equalTo(canEdit))
            .body("data.content[0].canDelete", equalTo(canDelete))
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
    ): UUID {
        val createdPostId =
            jwtTokenProvider.requestAs(writer)
                .contentType(ContentType.JSON)
                .body(mapOf("title" to "조직 글", "content" to "본문", "organizationId" to organizationId))
                .`when`()
                .post("/api/posts")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .extract()
                .path<String>("data.id")
        return UUID.fromString(createdPostId)
    }

    private fun updatePostTitle(
        requester: User,
        postId: UUID,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to "고친 제목"))
            .`when`()
            .patch("/api/posts/{postId}", postId)
            .then()

    private fun deletePost(
        requester: User,
        postId: UUID,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .delete("/api/posts/{postId}", postId)
            .then()

    private fun getNotifications(recipient: User): ValidatableResponse =
        jwtTokenProvider.requestAs(recipient)
            .`when`()
            .get("/api/notifications")
            .then()
            .statusCode(HttpStatus.OK.value())
}
