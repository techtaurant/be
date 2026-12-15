package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("글이 담긴 시리즈 내비게이션 통합 테스트")
class SeriesNavigationOpenApiIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var seriesRepository: SeriesRepository

    @Autowired
    private lateinit var seriesPostRepository: SeriesPostRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("시리즈 처음·중간·끝 글은 보이는 글 기준 위치와 앞뒤 글을 최대 2개씩 받고, 비공개 글은 쓴 사람에게만 센다")
    fun getPostSeriesNavigations_returnsWindowAtFirstMiddleAndLastPosition() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = saveSeries(owner, organization = null)
        val firstPostId = savePost(owner)
        val secondPostId = savePost(owner)
        val privatePostId = savePost(owner, status = PostStatusEnum.PRIVATE)
        val middlePostId = savePost(owner)
        val fourthPostId = savePost(owner)
        val lastPostId = savePost(owner)
        listOf(firstPostId, secondPostId, privatePostId, middlePostId, fourthPostId, lastPostId)
            .forEach { seriesPostRepository.appendPost(seriesId, it) }

        // When & Then
        getNavigations(firstPostId, viewer = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(seriesId.toString()))
            .body("data[0].organization", nullValue())
            .body("data[0].creatorId", equalTo(owner.id.toString()))
            .body("data[0].position", equalTo(1))
            .body("data[0].total", equalTo(5))
            .body("data[0].previous", empty<Any>())
            .body("data[0].next.postId", contains(secondPostId.toString(), middlePostId.toString()))
            .body("data[0].next.position", contains(2, 3))
        getNavigations(middlePostId, viewer = null)
            .body("data[0].position", equalTo(3))
            .body("data[0].previous.postId", contains(firstPostId.toString(), secondPostId.toString()))
            .body("data[0].next.postId", contains(fourthPostId.toString(), lastPostId.toString()))
            .body("data[0].next.position", contains(4, 5))
        getNavigations(lastPostId, viewer = null)
            .body("data[0].position", equalTo(5))
            .body("data[0].previous.postId", contains(middlePostId.toString(), fourthPostId.toString()))
            .body("data[0].next", empty<Any>())
        getNavigations(middlePostId, viewer = owner)
            .body("data[0].position", equalTo(4))
            .body("data[0].total", equalTo(6))
            .body("data[0].previous.postId", contains(secondPostId.toString(), privatePostId.toString()))
            .body("data[0].previous.position", contains(2, 3))
    }

    @Test
    @DisplayName("여러 시리즈에 담긴 글은 시리즈마다 내비게이션을 만든 순서로 받고, 차단한 작성자의 글은 앞뒤 글에서 빠진다")
    fun getPostSeriesNavigations_returnsEverySeriesContainingPost() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = saveMember(organization)
        val bannedAuthor = saveMember(organization)
        val viewer = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedAuthor))
        val currentPostId = savePost(author, organization.id)
        val earlierPostId = savePost(author, organization.id)
        val bannedPostId = savePost(bannedAuthor, organization.id)
        val laterPostIds = listOf(savePost(author, organization.id), savePost(author, organization.id))
        val endingSeriesId = saveSeries(author, organization)
        val startingSeriesId = saveSeries(author, organization)
        saveSeries(author, organization)
        listOf(earlierPostId, currentPostId).forEach { seriesPostRepository.appendPost(endingSeriesId, it) }
        (listOf(currentPostId, bannedPostId) + laterPostIds).forEach { seriesPostRepository.appendPost(startingSeriesId, it) }

        // When & Then
        getNavigations(currentPostId, viewer)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(endingSeriesId.toString(), startingSeriesId.toString()))
            .body("data.organization.id", contains(organization.id.toString(), organization.id.toString()))
            .body("data.position", contains(2, 1))
            .body("data.total", contains(2, 3))
            .body("data[0].previous.postId", contains(earlierPostId.toString()))
            .body("data[0].next", empty<Any>())
            .body("data[1].previous", empty<Any>())
            .body("data[1].next.postId", contains(*laterPostIds.map { it.toString() }.toTypedArray()))
        getNavigations(currentPostId, viewer = null)
            .body("data[1].total", equalTo(4))
            .body("data[1].next.postId", contains(bannedPostId.toString(), laterPostIds.first().toString()))
    }

    @Test
    @DisplayName("시리즈에 담기지 않은 글은 빈 목록을, 없는 글과 남의 비공개 글은 글 상세와 같은 404를 받는다")
    fun getPostSeriesNavigations_notInSeriesOrInaccessible() {
        // Given
        val author = userRepository.saveTestUser()
        val visitor = userRepository.saveTestUser()
        val privatePostId = savePost(author, status = PostStatusEnum.PRIVATE)
        seriesPostRepository.appendPost(saveSeries(author, organization = null), privatePostId)

        // When & Then
        getNavigations(savePost(author), viewer = null)
            .statusCode(HttpStatus.OK.value())
            .body("data", empty<Any>())
        getNavigations(privatePostId, viewer = author).body("data[0].position", equalTo(1))
        listOf(privatePostId, UUID.randomUUID()).forEach { postId ->
            getNavigations(postId, visitor)
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(PostStatus.POST_NOT_FOUND.getCustomStatusCode()))
        }
    }

    private fun saveMember(organization: Organization): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, user, OrganizationRole.MEMBER)
        return user
    }

    private fun saveSeries(
        creator: User,
        organization: Organization?,
    ): UUID =
        seriesRepository.save(
            Series(
                ownerUser = if (organization == null) creator else null,
                ownerOrganization = organization,
                creator = creator,
                title = "시리즈",
                description = null,
            ),
        ).id!!

    private fun savePost(
        author: User,
        organizationId: UUID? = null,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = author, status = status, organizationId = organizationId)).id!!

    private fun getNavigations(
        postId: UUID,
        viewer: User?,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).`when`().get("/open-api/posts/{postId}/series-navigation", postId).then()
}
