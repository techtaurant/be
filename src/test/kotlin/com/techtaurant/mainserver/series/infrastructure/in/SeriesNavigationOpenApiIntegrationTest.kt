package com.techtaurant.mainserver.series.infrastructure.`in`

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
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
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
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

    @Test
    @DisplayName("5편 시리즈의 3번째 글은 모든 회차를 시리즈 순서대로 받고, 회차마다 제목·작성 시각·읽는 시간이 글 상세와 같다")
    fun getPostSeriesNavigations_middlePost_returnsAllPostsWithReadingMinutes() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = saveSeries(owner, organization = null)
        val contents = listOf("가".repeat(500), "가".repeat(500) + "😀", "가".repeat(1_001), "가".repeat(1_501), "가".repeat(2_001))
        // 시리즈 순서가 작성 순서와 다르도록 마지막 회차부터 저장한다.
        val postIds = contents.reversed().map { savePost(owner, title = "${it.length}자 글", content = it) }.reversed()
        postIds.forEach { seriesPostRepository.appendPost(seriesId, it) }

        // When
        val response = getNavigations(postIds[2], viewer = null)

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("data[0].posts", hasSize<Any>(5))
            .body("data[0].posts.postId", equalTo(postIds.map { it.toString() }))
            .body("data[0].posts.position", contains(1, 2, 3, 4, 5))
            .body("data[0].posts.readingMinutes", contains(1, 2, 3, 4, 5))
            .body("data[0].posts.title", equalTo(postIds.map { getDetailValue(it, "title") }))
            .body("data[0].posts.createdAt", equalTo(postIds.map { getDetailValue(it, "createdAt") }))
            .body("data[0].posts.readingMinutes", equalTo(postIds.map { getDetailValue(it, "readingMinutes") }))
            .body("data[0].previous.readingMinutes", contains(1, 2))
            .body("data[0].next.readingMinutes", contains(4, 5))
    }

    @Test
    @DisplayName("남의 비공개 회차는 전체 회차에서 빠지고 뒤의 번호가 당겨지며, 회차 수가 전체 글 수와 같다")
    fun getPostSeriesNavigations_othersPrivatePost_excludesPostAndShiftsPositions() {
        // Given
        val owner = userRepository.saveTestUser()
        val visitor = userRepository.saveTestUser()
        val seriesId = saveSeries(owner, organization = null)
        val earlierPostId = savePost(owner)
        val privatePostId = savePost(owner, status = PostStatusEnum.PRIVATE)
        val laterPostIds = List(3) { savePost(owner) }
        (listOf(earlierPostId, privatePostId) + laterPostIds).forEach { seriesPostRepository.appendPost(seriesId, it) }

        // When
        val response = getNavigations(earlierPostId, visitor)

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("data[0].posts", hasSize<Any>(4))
            .body("data[0].total", equalTo(4))
            .body("data[0].posts.postId", equalTo((listOf(earlierPostId) + laterPostIds).map { it.toString() }))
            .body("data[0].posts.position", contains(1, 2, 3, 4))
    }

    @Test
    @DisplayName("시리즈 2개에 담긴 글은 시리즈마다 그 시리즈의 모든 회차를 받는다")
    fun getPostSeriesNavigations_postInTwoSeries_returnsAllPostsOfEachSeries() {
        // Given
        val owner = userRepository.saveTestUser()
        val currentPostId = savePost(owner)
        val sharedPostId = savePost(owner)
        val shortSeriesPostIds = listOf(sharedPostId, currentPostId)
        val longSeriesPostIds = listOf(currentPostId, savePost(owner), savePost(owner), sharedPostId)
        val shortSeriesId = saveSeries(owner, organization = null)
        val longSeriesId = saveSeries(owner, organization = null)
        shortSeriesPostIds.forEach { seriesPostRepository.appendPost(shortSeriesId, it) }
        longSeriesPostIds.forEach { seriesPostRepository.appendPost(longSeriesId, it) }

        // When
        val response = getNavigations(currentPostId, viewer = null)

        // Then
        response
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(shortSeriesId.toString(), longSeriesId.toString()))
            .body("data[0].posts", hasSize<Any>(2))
            .body("data[0].posts.postId", equalTo(shortSeriesPostIds.map { it.toString() }))
            .body("data[0].posts.position", contains(1, 2))
            .body("data[1].posts", hasSize<Any>(4))
            .body("data[1].posts.postId", equalTo(longSeriesPostIds.map { it.toString() }))
            .body("data[1].posts.position", contains(1, 2, 3, 4))
    }

    @Test
    @DisplayName("20편 시리즈 3개에 담긴 글도 2편 시리즈 하나에 담긴 글과 같은 DB 조회 횟수로 모든 회차를 받는다")
    fun getPostSeriesNavigations_morePostsAndSeries_keepsQueryCount() {
        // Given
        val owner = userRepository.saveTestUser()
        val twoPostIds = List(2) { savePost(owner) }
        val twentyPostIds = List(20) { savePost(owner) }
        listOf(twoPostIds, twentyPostIds, twentyPostIds, twentyPostIds).forEach { postIds ->
            val seriesId = saveSeries(owner, organization = null)
            postIds.forEach { seriesPostRepository.appendPost(seriesId, it) }
        }

        // When
        val twoPostsQueryCount = countRequestQueries { getNavigations(twoPostIds.first(), viewer = null).body("data[0].total", equalTo(2)) }
        val twentyPostsQueryCount =
            countRequestQueries {
                getNavigations(twentyPostIds.first(), viewer = null).body("data.posts.collect { it.size() }", contains(20, 20, 20))
            }

        // Then
        assertThat(twoPostsQueryCount).isPositive()
        assertThat(twentyPostsQueryCount).isEqualTo(twoPostsQueryCount)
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
                creator = creator,
                organizationId = organization?.id,
                title = "시리즈",
                description = null,
            ),
        ).id!!

    private fun savePost(
        author: User,
        organizationId: UUID? = null,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
        title: String = "글",
        content: String = "본문",
    ): UUID =
        postRepository.save(Post(title = title, content = content, author = author, status = status, organizationId = organizationId)).id!!

    private fun getDetailValue(
        postId: UUID,
        fieldName: String,
    ): Any =
        jwtTokenProvider.requestAs(null).`when`().get("/open-api/posts/{postId}", postId).then()
            .statusCode(HttpStatus.OK.value())
            .extract().path("data.$fieldName")

    // p6spy가 남기는 SQL 로그를 세고, 예약 작업의 조회가 섞이지 않도록 요청을 처리한 스레드의 것만 센다.
    private fun countRequestQueries(request: () -> Unit): Int {
        val sqlLogger = LoggerFactory.getLogger("p6spy") as Logger
        val sqlLogs = ListAppender<ILoggingEvent>().apply { start() }
        sqlLogger.addAppender(sqlLogs)
        try {
            request()
        } finally {
            sqlLogger.detachAppender(sqlLogs)
        }
        return sqlLogs.list.count { it.threadName.startsWith("http-nio") && it.formattedMessage.isNotBlank() }
    }

    private fun getNavigations(
        postId: UUID,
        viewer: User?,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).`when`().get("/open-api/posts/{postId}/series-navigation", postId).then()
}
