package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("글 공동 저자 저장소 통합 테스트")
class PostCoauthorJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    @DisplayName("공동 저자를 더하면 이미 지정된 사용자는 건너뛰고 글별 공동 저자로 조회된다")
    fun savedCoauthorsAreFoundByPostWithoutDuplicates() {
        // Given
        val author = userRepository.saveTestUser()
        val firstCoauthor = userRepository.saveTestUser()
        val secondCoauthor = userRepository.saveTestUser()
        val post = savePost(author)
        postCoauthorRepository.saveCoauthors(post.id!!, listOf(firstCoauthor.id!!))

        // When
        val savedCount = postCoauthorRepository.saveCoauthors(post.id!!, listOf(firstCoauthor.id!!, secondCoauthor.id!!))

        // Then
        assertThat(savedCount).isEqualTo(1)
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(post.id!!)).containsExactly(firstCoauthor.id, secondCoauthor.id)
    }

    @Test
    @DisplayName("사용자가 공동 저자인 글을 조회하면 그 사용자가 지정된 글만 최근에 지정된 순서대로 나온다")
    fun findPostIdsByCoauthorIdReturnsOnlyCoauthoredPosts() {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = userRepository.saveTestUser()
        val otherUser = userRepository.saveTestUser()
        val earlierPost = savePost(author)
        val laterPost = savePost(author)
        val otherPost = savePost(author)
        postCoauthorRepository.saveCoauthors(earlierPost.id!!, listOf(coauthor.id!!))
        postCoauthorRepository.saveCoauthors(laterPost.id!!, listOf(coauthor.id!!))
        postCoauthorRepository.saveCoauthors(otherPost.id!!, listOf(otherUser.id!!))

        // When
        val coauthoredPostIds = postCoauthorRepository.findPostIdsByCoauthorId(coauthor.id!!)

        // Then
        assertThat(coauthoredPostIds).containsExactly(laterPost.id, earlierPost.id)
    }

    @Test
    @DisplayName("글을 삭제하면 그 글의 공동 저자 연결도 함께 삭제된다")
    fun deletingPostRemovesItsCoauthors() {
        // Given
        val author = userRepository.saveTestUser()
        val coauthor = userRepository.saveTestUser()
        val post = savePost(author)
        postCoauthorRepository.saveCoauthors(post.id!!, listOf(coauthor.id!!))

        // When
        postRepository.delete(post)

        // Then
        assertThat(postCoauthorRepository.findCoauthorIdsByPostId(post.id!!)).isEmpty()
        assertThat(postCoauthorRepository.findPostIdsByCoauthorId(coauthor.id!!)).isEmpty()
    }

    private fun savePost(author: User): Post = postRepository.save(Post(title = "글", content = "본문", author = author))
}
