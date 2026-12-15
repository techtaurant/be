package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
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
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("글 작성·수정 시 시리즈 담기 통합 테스트")
class PostSeriesIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var seriesRepository: SeriesRepository

    @Autowired
    private lateinit var seriesPostRepository: SeriesPostRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var dsl: DSLContext

    @Test
    @DisplayName("글을 발행하면서 고른 개인 시리즈와 조직 시리즈마다 맨 뒤에 담긴다")
    fun createPost_publishedWithSeries_appendsToEachSeries() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val personalSeriesId = savePersonalSeries(author)
        val otherPersonalSeriesId = savePersonalSeries(author)
        val existingPostId = postRepository.save(Post(title = "기존 글", content = "본문", author = author)).id!!
        seriesPostRepository.appendPost(personalSeriesId, existingPostId)
        val organizationSeriesId = saveOrganizationSeries(organization)

        // When
        val personalPostId = createPost(author, mapOf("seriesIds" to listOf(personalSeriesId, otherPersonalSeriesId)))
        val organizationPostId =
            createPost(author, mapOf("organizationId" to organization.id, "seriesIds" to listOf(organizationSeriesId)))

        // Then
        assertThat(seriesPostRepository.findPostIdsBySeriesId(personalSeriesId)).containsExactly(existingPostId, personalPostId)
        assertThat(seriesPostRepository.findPostIdsBySeriesId(otherPersonalSeriesId)).containsExactly(personalPostId)
        assertThat(seriesPostRepository.findPostIdsBySeriesId(organizationSeriesId)).containsExactly(organizationPostId)
    }

    @Test
    @DisplayName("다른 사람의 시리즈, 다른 주인의 글을 담는 시리즈, 발행하지 않은 글은 거절하고 글을 만들지 않는다")
    fun createPost_notContainableSeries_rejectsWithoutCreatingPost() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, author, OrganizationRole.MEMBER)
        val othersSeriesId = savePersonalSeries(userRepository.saveTestUser())
        val organizationSeriesId = saveOrganizationSeries(organization)
        val personalSeriesId = savePersonalSeries(author)

        // When & Then
        requestCreatePost(author, mapOf("seriesIds" to listOf(othersSeriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))
        requestCreatePost(author, mapOf("seriesIds" to listOf(organizationSeriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        requestCreatePost(author, mapOf("status" to PostStatusEnum.DRAFT, "seriesIds" to listOf(personalSeriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        assertThat(dsl.fetchCount(POSTS, POSTS.AUTHOR_ID.eq(author.id))).isZero()
        assertThat(seriesPostRepository.findPostIdsBySeriesId(personalSeriesId)).isEmpty()
    }

    @Test
    @DisplayName("글을 고치면서 시리즈 목록을 보내면 새 시리즈 맨 뒤에 담고 빠진 시리즈에서 빼며, 빈 목록이면 모두 뺀다")
    fun updatePost_seriesIds_addsAndRemovesSeries() {
        // Given
        val author = userRepository.saveTestUser()
        val (keptSeriesId, removedSeriesId, addedSeriesId) = List(3) { savePersonalSeries(author) }
        val existingPostId = postRepository.save(Post(title = "기존 글", content = "본문", author = author)).id!!
        seriesPostRepository.appendPost(addedSeriesId, existingPostId)
        val postId = createPost(author, mapOf("seriesIds" to listOf(keptSeriesId, removedSeriesId)))

        // When
        updatePost(author, postId, mapOf("seriesIds" to listOf(keptSeriesId, addedSeriesId))).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactlyInAnyOrder(keptSeriesId, addedSeriesId)
        assertThat(seriesPostRepository.findPostIdsBySeriesId(addedSeriesId)).containsExactly(existingPostId, postId)

        // 시리즈 목록을 생략하면 그대로 두고, 빈 목록을 보내면 모두 뺀다.
        updatePost(author, postId, mapOf("title" to "고친 제목")).statusCode(HttpStatus.OK.value())
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactlyInAnyOrder(keptSeriesId, addedSeriesId)
        updatePost(author, postId, mapOf("seriesIds" to emptyList<UUID>())).statusCode(HttpStatus.OK.value())
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).isEmpty()
    }

    @Test
    @DisplayName("임시저장 글을 발행하면서 시리즈를 담고, 작성자가 다룰 수 없는 공동 저자의 시리즈는 목록에서 빠져도 그대로 둔다")
    fun updatePost_publishDraftWithSeries_keepsCoauthorSeries() {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = saveMutualFollower(author)
        val authorSeriesId = savePersonalSeries(author)
        val coauthorSeriesId = savePersonalSeries(coauthor)
        val othersSeriesId = savePersonalSeries(userRepository.saveTestUser())
        val postId = createPost(author, mapOf("status" to PostStatusEnum.DRAFT, "coauthorIds" to listOf(coauthor.id)))

        // When & Then
        updatePost(author, postId, mapOf("status" to PostStatusEnum.PUBLISHED, "seriesIds" to listOf(authorSeriesId)))
            .statusCode(HttpStatus.OK.value())
        updatePost(coauthor, postId, mapOf("seriesIds" to listOf(authorSeriesId, coauthorSeriesId)))
            .statusCode(HttpStatus.OK.value())
        updatePost(author, postId, mapOf("seriesIds" to listOf(othersSeriesId)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactlyInAnyOrder(authorSeriesId, coauthorSeriesId)

        updatePost(author, postId, mapOf("seriesIds" to emptyList<UUID>())).statusCode(HttpStatus.OK.value())
        assertThat(seriesPostRepository.findSeriesIdsByPostId(postId)).containsExactly(coauthorSeriesId)
    }

    private fun saveMutualFollower(user: User): User {
        val follower = userRepository.saveTestUser()
        userFollowRepository.save(UserFollow(user, follower))
        userFollowRepository.save(UserFollow(follower, user))
        return follower
    }

    private fun savePersonalSeries(owner: User): UUID =
        seriesRepository.save(Series(ownerUser = owner, ownerOrganization = null, creator = owner, title = "시리즈", description = null)).id!!

    private fun saveOrganizationSeries(organization: Organization): UUID {
        val creator = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, creator, OrganizationRole.MEMBER)
        return seriesRepository.save(
            Series(ownerUser = null, ownerOrganization = organization, creator = creator, title = "시리즈", description = null),
        ).id!!
    }

    private fun createPost(
        author: User,
        extraFields: Map<String, Any?>,
    ): UUID {
        val createdPostId =
            requestCreatePost(author, extraFields)
                .statusCode(HttpStatus.CREATED.value())
                .extract()
                .path<String>("data.id")
        return UUID.fromString(createdPostId)
    }

    private fun requestCreatePost(
        author: User,
        extraFields: Map<String, Any?>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to "글", "content" to "본문") + extraFields)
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
}
