package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.enums.PostCoauthorCandidateState
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.time.Instant
import java.util.UUID

@DisplayName("글쓰기 보조 API(발행 대상·공동 저자 후보) 통합 테스트")
class PostWriteAssistIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("발행 대상은 내 블로그와 내가 멤버인 조직을 가입한 순서대로 역할과 함께 돌려준다")
    fun getPublishTargets_returnsMeAndMyOrganizations() {
        // Given
        val user = userRepository.saveTestUser()
        val laterJoinedOrganization = organizationRepository.saveTestOrganization("나중에 가입한 조직")
        val earlierJoinedOrganization = organizationRepository.saveTestOrganization("먼저 가입한 조직")
        organizationRepository.saveTestOrganization("가입하지 않은 조직")
        organizationMemberRepository.saveTestMember(laterJoinedOrganization, user, OrganizationRole.MEMBER, joinedAt = Instant.now())
        organizationMemberRepository.saveTestMember(
            earlierJoinedOrganization,
            user,
            OrganizationRole.ADMIN,
            joinedAt = Instant.now().minusSeconds(60),
        )

        // When & Then
        jwtTokenProvider.requestAs(user)
            .`when`()
            .get("/api/users/me/publish-targets")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body("data.user.id", equalTo(user.id.toString()))
            .body("data.user.name", equalTo(user.name))
            .body("data.organizations.id", contains(earlierJoinedOrganization.id.toString(), laterJoinedOrganization.id.toString()))
            .body("data.organizations.name", contains("먼저 가입한 조직", "나중에 가입한 조직"))
            .body("data.organizations.role", contains("ADMIN", "MEMBER"))
            .body("data.organizations[0].logoUrl", nullValue())
    }

    @Test
    @DisplayName("공동 저자 후보는 팔로우 관계 라벨을 붙이고 맞팔로우만 추가할 수 있으며, 이름으로 거른다")
    fun getCoauthorCandidates_personalPost_labelsFollowRelation() {
        // Given
        val author = userRepository.saveTestUser()
        val follower = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(follower, author))
        val following = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(author, following))
        val mutualFollower = saveMutualFollower(author)
        userRepository.saveTestUser()

        // When
        val candidates = getCoauthorCandidates(author, name = null, organizationId = null).statusCode(HttpStatus.OK.value())

        // Then
        candidates
            .body("data.userId", contains(mutualFollower.id.toString(), following.id.toString(), follower.id.toString()))
            .body("data.followRelation", contains("MUTUAL", "FOLLOWING", "FOLLOWER"))
            .body("data.state", contains("ADDABLE", "NOT_MUTUAL_FOLLOW", "NOT_MUTUAL_FOLLOW"))
            .body("data.isOrganizationMember", contains(nullValue(), nullValue(), nullValue()))
        getCoauthorCandidates(author, name = following.name.uppercase().substring(4), organizationId = null)
            .body("data.userId", contains(following.id.toString()))
        assertCandidateStatesMatchPostCreation(author, organizationId = null)
    }

    @Test
    @DisplayName("조직 글의 공동 저자 후보는 조직 멤버 여부를 붙이고, 막힌 이유가 글 작성 시 오류와 같다")
    fun getCoauthorCandidates_organizationPost_marksNonMembersBlocked() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val memberMutualFollower = saveMutualFollower(author)
        organizationMemberRepository.saveTestMember(organization, memberMutualFollower, OrganizationRole.MEMBER)
        val nonMemberMutualFollower = saveMutualFollower(author)
        val memberFollowing = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(author, memberFollowing))
        organizationMemberRepository.saveTestMember(organization, memberFollowing, OrganizationRole.MEMBER)

        // When
        val candidates = getCoauthorCandidates(author, name = null, organizationId = organization.id).statusCode(HttpStatus.OK.value())

        // Then
        candidates
            .body(
                "data.userId",
                contains(memberMutualFollower.id.toString(), nonMemberMutualFollower.id.toString(), memberFollowing.id.toString()),
            )
            .body("data.isOrganizationMember", contains(true, false, true))
            .body("data.state", contains("ADDABLE", "NOT_ORGANIZATION_MEMBER", "NOT_MUTUAL_FOLLOW"))
        assertCandidateStatesMatchPostCreation(author, organization.id)
    }

    @Test
    @DisplayName("조직 공동 저자 후보는 그 조직 멤버만 조회할 수 있고, 없는 조직이면 404다")
    fun getCoauthorCandidates_notMemberOrMissingOrganization_rejects() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val nonMember = userRepository.saveTestUser()

        // When & Then
        getCoauthorCandidates(nonMember, name = null, organizationId = organization.id)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        getCoauthorCandidates(nonMember, name = null, organizationId = UUID.randomUUID())
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    // 후보에 ADDABLE로 보인 사람은 글 작성에서 받아들여지고, 막힌 사람은 그 이유와 같은 오류로 거절되는지 확인한다.
    private fun assertCandidateStatesMatchPostCreation(
        author: User,
        organizationId: UUID?,
    ) {
        val candidates =
            getCoauthorCandidates(author, name = null, organizationId = organizationId)
                .extract()
                .jsonPath()
                .getList("data", Map::class.java)
        assertThat(candidates).isNotEmpty()

        candidates.forEach { candidate ->
            val candidateUserId = UUID.fromString(candidate["userId"] as String)
            val createPostResponse = requestCreatePost(author, organizationId, candidateUserId)
            when (PostCoauthorCandidateState.valueOf(candidate["state"] as String)) {
                PostCoauthorCandidateState.ADDABLE -> createPostResponse.statusCode(HttpStatus.CREATED.value())
                PostCoauthorCandidateState.NOT_MUTUAL_FOLLOW ->
                    createPostResponse
                        .statusCode(HttpStatus.BAD_REQUEST.value())
                        .body("status", equalTo(PostStatus.COAUTHOR_NOT_MUTUAL_FOLLOW.getCustomStatusCode()))
                PostCoauthorCandidateState.NOT_ORGANIZATION_MEMBER ->
                    createPostResponse
                        .statusCode(HttpStatus.BAD_REQUEST.value())
                        .body("status", equalTo(PostStatus.COAUTHOR_NOT_ORGANIZATION_MEMBER.getCustomStatusCode()))
            }
        }
    }

    private fun saveMutualFollower(user: User): User {
        val follower = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(user, follower))
        userFollowRepository.save(UserFollow(follower, user))
        return follower
    }

    private fun getCoauthorCandidates(
        requester: User,
        name: String?,
        organizationId: UUID?,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .apply {
                name?.let { queryParam("name", it) }
                organizationId?.let { queryParam("organizationId", it) }
            }
            .`when`()
            .get("/api/users/me/coauthor-candidates")
            .then()

    private fun requestCreatePost(
        author: User,
        organizationId: UUID?,
        coauthorId: UUID,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to "글", "content" to "본문", "organizationId" to organizationId, "coauthorIds" to listOf(coauthorId)))
            .`when`()
            .post("/api/posts")
            .then()
}
