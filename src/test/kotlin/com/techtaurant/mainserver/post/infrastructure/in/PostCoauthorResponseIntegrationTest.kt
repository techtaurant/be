package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import java.util.UUID

@DisplayName("글 목록·상세 응답의 공동 저자와 시리즈 수 통합 테스트")
class PostCoauthorResponseIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var seriesRepository: SeriesRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    // 목록 한 번에 글 수만큼 조회가 반복되지 않는지 호출 횟수로 확인한다.
    @MockitoSpyBean
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @MockitoSpyBean
    private lateinit var seriesPostRepository: SeriesPostRepository

    @Test
    @DisplayName("글 목록은 글마다 공동 저자를 지정된 순서로, 담긴 시리즈 수와 함께 일괄 조회해 내려준다")
    fun getPosts_coauthorsAndSeriesCount_loadsInBatch() {
        // Given
        val author = userRepository.saveTestUser()
        val firstCoauthor = userRepository.saveTestUser()
        val secondCoauthor = userRepository.saveTestUser()
        val coauthoredPostId = savePost(author)
        val seriesPostId = savePost(author)
        postCoauthorRepository.saveCoauthors(coauthoredPostId, listOf(firstCoauthor.id!!))
        postCoauthorRepository.saveCoauthors(coauthoredPostId, listOf(secondCoauthor.id!!))
        seriesPostRepository.appendPost(saveSeries(author), seriesPostId)
        seriesPostRepository.appendPost(saveSeries(author), seriesPostId)
        Mockito.clearInvocations(postCoauthorRepository, seriesPostRepository)

        // When
        val response =
            jwtTokenProvider.requestAs(null)
                .`when`()
                .get("/open-api/posts")
                .then()
                .statusCode(HttpStatus.OK.value())

        // Then
        val coauthoredItem = "data.content.find { it.id == '$coauthoredPostId' }"
        val seriesItem = "data.content.find { it.id == '$seriesPostId' }"
        response
            .body("$coauthoredItem.coauthors.id", contains(firstCoauthor.id.toString(), secondCoauthor.id.toString()))
            .body("$coauthoredItem.coauthors[0].name", equalTo(firstCoauthor.name))
            .body("$coauthoredItem.coauthors[0].profileImageUrl", equalTo("https://example.com/profile.jpg"))
            .body("$coauthoredItem.seriesCount", equalTo(0))
            .body("$seriesItem.coauthors", empty<Any>())
            .body("$seriesItem.seriesCount", equalTo(2))
        assertThat(invokedMethodNames(postCoauthorRepository)).containsOnlyOnce("findCoauthorIdsByPostIds")
            .doesNotContain("findCoauthorIdsByPostId")
        assertThat(invokedMethodNames(seriesPostRepository)).containsExactly("countSeriesByPostIds")
    }

    @Test
    @DisplayName("글 상세는 공동 저자를 지정된 순서로 내려주고, 공동 저자가 없으면 빈 배열을 내려준다")
    fun getPostDetail_coauthors_returnsInDesignatedOrder() {
        // Given
        val author = userRepository.saveTestUser()
        val firstCoauthor = userRepository.saveTestUser()
        val secondCoauthor = userRepository.saveTestUser()
        val coauthoredPostId = savePost(author)
        val soloPostId = savePost(author)
        postCoauthorRepository.saveCoauthors(coauthoredPostId, listOf(firstCoauthor.id!!))
        postCoauthorRepository.saveCoauthors(coauthoredPostId, listOf(secondCoauthor.id!!))

        // When & Then
        getPostDetail(coauthoredPostId)
            .body("data.coauthors.id", contains(firstCoauthor.id.toString(), secondCoauthor.id.toString()))
            .body("data.coauthors.name", contains(firstCoauthor.name, secondCoauthor.name))
            .body("data.coauthors[1].profileImageUrl", equalTo("https://example.com/profile.jpg"))
        getPostDetail(soloPostId)
            .body("data.coauthors", empty<Any>())
    }

    private fun invokedMethodNames(spy: Any): List<String> = Mockito.mockingDetails(spy).invocations.map { it.method.name }

    private fun savePost(author: User): UUID = postRepository.save(Post(title = "글", content = "본문", author = author)).id!!

    private fun saveSeries(creator: User): UUID =
        seriesRepository.save(
            Series(ownerUser = creator, ownerOrganization = null, creator = creator, title = "시리즈", description = null),
        ).id!!

    private fun getPostDetail(postId: UUID) =
        jwtTokenProvider.requestAs(null)
            .`when`()
            .get("/open-api/posts/{postId}", postId)
            .then()
            .statusCode(HttpStatus.OK.value())
}
