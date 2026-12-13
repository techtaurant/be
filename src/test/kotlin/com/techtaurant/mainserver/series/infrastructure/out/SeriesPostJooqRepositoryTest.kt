package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Series.Companion.SERIES
import com.techtaurant.mainserver.jooq.tables.SeriesPosts.Companion.SERIES_POSTS
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.jooq.DSLContext
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.util.UUID

@DisplayName("시리즈-글 연결 저장소 통합 테스트")
class SeriesPostJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var seriesPostRepository: SeriesPostRepository

    @Autowired
    private lateinit var seriesRepository: SeriesRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var dsl: DSLContext

    @Test
    @DisplayName("시리즈에 글을 더하면 비어 있을 때는 가운데 rank, 그다음부터는 가장 뒤 rank의 다음 값으로 담긴다")
    fun appendedPostsAreOrderedAtTheEnd() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = saveSeries(owner)
        val firstPost = savePost(owner)
        val secondPost = savePost(owner)

        // When
        val firstRank = seriesPostRepository.appendPost(seriesId, firstPost.id!!)
        val secondRank = seriesPostRepository.appendPost(seriesId, secondPost.id!!)

        // Then
        assertThat(firstRank).isEqualTo("0|hzzzzz:")
        assertThat(secondRank).isEqualTo("0|i00007:")
        assertThat(findPostIdsInOrder(seriesId)).containsExactly(firstPost.id, secondPost.id)
    }

    @Test
    @DisplayName("일부 글의 rank만 넘기면 그 글만 다른 글 사이로 옮겨진다")
    fun updateRanksMovesOnlyGivenPosts() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = saveSeries(owner)
        val posts = List(3) { savePost(owner) }
        posts.forEach { seriesPostRepository.appendPost(seriesId, it.id!!) }

        // When
        val updatedCount = seriesPostRepository.updateRanks(seriesId, mapOf(posts[2].id!! to "0|hzzzzz:i"))

        // Then
        assertThat(updatedCount).isEqualTo(1)
        assertThat(findPostIdsInOrder(seriesId)).containsExactly(posts[0].id, posts[2].id, posts[1].id)
    }

    @Test
    @DisplayName("여러 글이 같은 rank를 가져도 저장되고 글 ID 순으로 정렬된다")
    fun updateRanksAllowsOverlappingRanks() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = saveSeries(owner)
        val posts = List(2) { savePost(owner) }
        posts.forEach { seriesPostRepository.appendPost(seriesId, it.id!!) }
        val sameRank = "0|a00000:"

        // When
        val updatedCount = seriesPostRepository.updateRanks(seriesId, posts.associate { it.id!! to sameRank })

        // Then
        assertThat(updatedCount).isEqualTo(2)
        assertThat(findPostIdsInOrder(seriesId)).containsExactlyElementsOf(posts.map { it.id }.sortedBy { it.toString() })
    }

    @Test
    @DisplayName("글이 담긴 시리즈를 조회하면 그 글을 담은 시리즈만 나온다")
    fun findSeriesIdsByPostIdReturnsOnlySeriesContainingPost() {
        // Given
        val owner = userRepository.saveTestUser()
        val firstSeriesId = saveSeries(owner)
        val secondSeriesId = saveSeries(owner)
        val otherSeriesId = saveSeries(owner)
        val post = savePost(owner)
        seriesPostRepository.appendPost(firstSeriesId, post.id!!)
        seriesPostRepository.appendPost(secondSeriesId, post.id!!)
        seriesPostRepository.appendPost(otherSeriesId, savePost(owner).id!!)

        // When
        val seriesIds = seriesPostRepository.findSeriesIdsByPostId(post.id!!)

        // Then
        assertThat(seriesIds).containsExactly(firstSeriesId, secondSeriesId)
    }

    @Test
    @DisplayName("글을 삭제하면 그 글의 시리즈 연결만 삭제되고 시리즈와 다른 글의 연결은 남는다")
    fun deletingPostRemovesOnlyItsLinks() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = saveSeries(owner)
        val deletedPost = savePost(owner)
        val remainingPost = savePost(owner)
        seriesPostRepository.appendPost(seriesId, deletedPost.id!!)
        seriesPostRepository.appendPost(seriesId, remainingPost.id!!)

        // When
        postRepository.delete(deletedPost)

        // Then
        assertThat(seriesPostRepository.findSeriesIdsByPostId(deletedPost.id!!)).isEmpty()
        assertThat(findPostIdsInOrder(seriesId)).containsExactly(remainingPost.id)
        assertThat(seriesRepository.findById(seriesId)).isNotNull()
    }

    @Test
    @DisplayName("시리즈를 삭제하면 연결만 삭제되고 담겨 있던 글은 남는다")
    fun deletingSeriesRemovesLinksButKeepsPosts() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = saveSeries(owner)
        val post = savePost(owner)
        seriesPostRepository.appendPost(seriesId, post.id!!)

        // When
        dsl.deleteFrom(SERIES).where(SERIES.ID.eq(seriesId)).execute()

        // Then
        assertThat(seriesPostRepository.findSeriesIdsByPostId(post.id!!)).isEmpty()
        assertThat(postRepository.findById(post.id!!)).isPresent()
    }

    private fun saveSeries(owner: User): UUID =
        seriesRepository.save(Series(ownerUser = owner, ownerOrganization = null, creator = owner, title = "시리즈", description = null)).id!!

    private fun savePost(author: User): Post = postRepository.save(Post(title = "글", content = "본문", author = author))

    private fun findPostIdsInOrder(seriesId: UUID): List<UUID?> =
        dsl.select(SERIES_POSTS.POST_ID)
            .from(SERIES_POSTS)
            .where(SERIES_POSTS.SERIES_ID.eq(seriesId))
            .orderBy(SERIES_POSTS.RANK, SERIES_POSTS.POST_ID)
            .fetch(SERIES_POSTS.POST_ID)
}
