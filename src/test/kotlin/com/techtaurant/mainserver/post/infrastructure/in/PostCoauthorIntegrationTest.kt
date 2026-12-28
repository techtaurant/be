package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.jooq.DSLContext
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("공동 저자 지정과 수정 권한 통합 테스트")
class PostCoauthorIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var dsl: DSLContext

    @Test
    @DisplayName("맞팔로우인 사용자를 공동 저자로 지정해 글을 쓰면 공동 저자가 저장된다")
    fun createPost_mutualFollowCoauthor_savesCoauthor() {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = saveMutualFollower(author)

        // When
        val postId = createPost(author, coauthorIds = listOf(coauthor.id!!, coauthor.id!!))

        // Then
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(postId)).containsExactly(coauthor.id)
    }

    @Test
    @DisplayName("맞팔로우가 아닌 사용자, 작성자 본인, 조직 글의 비멤버, 10명 초과를 공동 저자로 보내면 거절하고 글을 만들지 않는다")
    fun createPost_invalidCoauthors_rejectsWithoutCreatingPost() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val oneWayFollowing = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(author, oneWayFollowing))
        val nonMemberMutualFollower = saveMutualFollower(author)
        val elevenMutualFollowerIds = (1..11).map { saveMutualFollower(author).id!! }

        // When & Then
        requestCreatePost(author, null, listOf(oneWayFollowing.id!!))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(PostStatus.COAUTHOR_NOT_MUTUAL_FOLLOW.getCustomStatusCode()))
        requestCreatePost(author, null, listOf(author.id!!))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(PostStatus.CANNOT_ADD_SELF_AS_COAUTHOR.getCustomStatusCode()))
        requestCreatePost(author, organization.id, listOf(nonMemberMutualFollower.id!!))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(PostStatus.COAUTHOR_NOT_ORGANIZATION_MEMBER.getCustomStatusCode()))
        requestCreatePost(author, null, elevenMutualFollowerIds).statusCode(HttpStatus.BAD_REQUEST.value())
        assertThat(dsl.fetchCount(POSTS, POSTS.AUTHOR_ID.eq(author.id))).isZero()

        // 조직 멤버인 맞팔로우 사용자는 조직 글의 공동 저자가 될 수 있다.
        organizationMemberRepository.saveTestMember(organization, nonMemberMutualFollower, OrganizationRole.MEMBER)
        requestCreatePost(author, organization.id, listOf(nonMemberMutualFollower.id!!)).statusCode(HttpStatus.CREATED.value())
    }

    @Test
    @DisplayName("공동 저자는 글을 고칠 수 있지만 지울 수 없고, 공동 저자 목록도 바꿀 수 없다")
    fun updatePost_coauthor_canEditButCannotDeleteOrChangeCoauthors() {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = saveMutualFollower(author)
        val otherMutualFollower = saveMutualFollower(author)
        val postId = createPost(author, coauthorIds = listOf(coauthor.id!!))

        // When & Then
        updatePost(coauthor, postId, mapOf("title" to "공동 저자가 고친 제목", "coauthorIds" to listOf(coauthor.id)))
            .statusCode(HttpStatus.OK.value())
            .body("data.title", equalTo("공동 저자가 고친 제목"))
        jwtTokenProvider.requestAs(coauthor)
            .`when`()
            .get("/open-api/posts/{postId}", postId)
            .then()
            .body("data.canEdit", equalTo(true))
            .body("data.canDelete", equalTo(false))
        updatePost(coauthor, postId, mapOf("coauthorIds" to listOf(coauthor.id, otherMutualFollower.id)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(PostStatus.CANNOT_MODIFY_COAUTHORS.getCustomStatusCode()))
        deletePost(coauthor, postId)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(PostStatus.CANNOT_MODIFY_OTHERS_POST.getCustomStatusCode()))
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(postId)).containsExactly(coauthor.id)
        assertThat(dsl.fetchCount(POSTS, POSTS.ID.eq(postId))).isOne()
    }

    @Test
    @DisplayName("작성자는 공동 저자 목록을 교체하고 빈 목록으로 모두 해제하며, 새로 더하는 사용자만 맞팔로우를 확인한다")
    fun updatePost_author_replacesCoauthors() {
        // Given
        val author = userRepository.saveTestUser()
        val unfollowedCoauthor = saveMutualFollower(author)
        val removedCoauthor = saveMutualFollower(author)
        val addedCoauthor = saveMutualFollower(author)
        val stranger = userRepository.saveTestUser()
        val postId = createPost(author, coauthorIds = listOf(unfollowedCoauthor.id!!, removedCoauthor.id!!))
        userFollowRepository.deleteMutualFollows(author.id!!, unfollowedCoauthor.id!!)

        // When & Then
        updatePost(author, postId, mapOf("coauthorIds" to listOf(unfollowedCoauthor.id, stranger.id)))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(PostStatus.COAUTHOR_NOT_MUTUAL_FOLLOW.getCustomStatusCode()))
        updatePost(author, postId, mapOf("coauthorIds" to listOf(unfollowedCoauthor.id, addedCoauthor.id)))
            .statusCode(HttpStatus.OK.value())
        assertThat(
            postCoauthorRepository.findCoauthorIdsByPostId(postId),
        ).containsExactlyInAnyOrder(unfollowedCoauthor.id, addedCoauthor.id)

        // 빠진 공동 저자는 더 이상 글을 고칠 수 없다.
        updatePost(removedCoauthor, postId, mapOf("title" to "빠진 공동 저자"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(PostStatus.CANNOT_MODIFY_OTHERS_POST.getCustomStatusCode()))

        updatePost(author, postId, mapOf("coauthorIds" to emptyList<UUID>())).statusCode(HttpStatus.OK.value())
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(postId)).isEmpty()
    }

    @Test
    @DisplayName("조직 글의 공동 저자는 조직 멤버인 동안만 글을 고칠 수 있다")
    fun updatePost_organizationCoauthorLeftOrganization_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = userRepository.saveTestUser()
        val coauthor = saveMutualFollower(author)
        listOf(author, coauthor).forEach { organizationMemberRepository.saveTestMember(organization, it, OrganizationRole.MEMBER) }
        val postId = createPost(author, organization.id, listOf(coauthor.id!!))
        updatePost(coauthor, postId, mapOf("title" to "멤버일 때 고친 제목")).statusCode(HttpStatus.OK.value())

        // When
        organizationMemberRepository.deleteByOrganizationIdAndUserId(organization.id!!, coauthor.id!!)

        // Then
        updatePost(coauthor, postId, mapOf("title" to "떠난 뒤 고친 제목"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(PostStatus.CANNOT_MODIFY_OTHERS_POST.getCustomStatusCode()))
    }

    @ParameterizedTest
    @ValueSource(strings = ["PRIVATE", "DRAFT"])
    @DisplayName("공동 저자는 비공개·임시 저장 글도 상세·임시 저장·내 글 상세로 조회하고, 공동 저자가 아닌 사용자는 404를 받는다")
    fun getPostDetail_unpublishedPost_coauthorCanReadButOthersCannot(status: String) {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = saveMutualFollower(author)
        val stranger = userRepository.saveTestUser()
        val postId = createPost(author, coauthorIds = listOf(coauthor.id!!), status = status)

        // When & Then
        POST_DETAIL_PATHS.forEach { path ->
            getPost(coauthor, path, postId).statusCode(HttpStatus.OK.value()).body("data.id", equalTo(postId.toString()))
            getPost(stranger, path, postId)
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(PostStatus.POST_NOT_FOUND.getCustomStatusCode()))
        }
    }

    private fun saveMutualFollower(user: User): User {
        val follower = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(user, follower))
        userFollowRepository.save(UserFollow(follower, user))
        return follower
    }

    private fun createPost(
        author: User,
        organizationId: UUID? = null,
        coauthorIds: List<UUID>,
        status: String? = null,
    ): UUID {
        val createdPostId =
            requestCreatePost(author, organizationId, coauthorIds, status)
                .statusCode(HttpStatus.CREATED.value())
                .extract()
                .path<String>("data.id")
        return UUID.fromString(createdPostId)
    }

    private fun requestCreatePost(
        author: User,
        organizationId: UUID?,
        coauthorIds: List<UUID>,
        status: String? = null,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .body(
                mapOf(
                    "title" to "글",
                    "content" to "본문",
                    "organizationId" to organizationId,
                    "coauthorIds" to coauthorIds,
                    "status" to status,
                ),
            )
            .`when`()
            .post("/api/posts")
            .then()

    private fun updatePost(
        requester: User,
        postId: UUID,
        body: Map<String, Any?>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(body)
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

    private fun getPost(
        requester: User,
        path: String,
        postId: UUID,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .get(path, postId)
            .then()

    companion object {
        private val POST_DETAIL_PATHS = listOf("/open-api/posts/{postId}", "/api/posts/drafts/{postId}", "/api/users/me/posts/{postId}")
    }
}
