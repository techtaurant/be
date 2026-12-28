package com.techtaurant.mainserver.base

import com.techtaurant.mainserver.comment.entity.Comment
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserFollow
import com.techtaurant.mainserver.user.infrastructure.out.UserFollowRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.annotation.Transactional

@Transactional
@DisplayName("컬럼이 늘어난 테이블 조회 통합 테스트")
class AddedColumnReadIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userFollowRepository: UserFollowRepository

    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var commentRepository: CommentRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("users에 컬럼이 늘어도 글의 카테고리와 태그, 팔로우한 사람을 전과 같이 읽는다")
    fun readPostAndFollows_usersColumnAdded_returnsSameResult() {
        // Given
        val author = userRepository.saveTestUser()
        val follower = userRepository.saveTestUser()
        val followerId = follower.id!!
        val postId = savePostWithCategoryAndTag(author).id!!
        userFollowRepository.save(UserFollow(follower = follower, following = author))
        val postBefore = postRepository.findPostDetailById(postId)!!
        val followsBefore = userFollowRepository.findAllByFollowerIdOrderByCreatedAtDesc(followerId)

        // When
        addColumn("users")

        // Then
        assertAll(
            { assertSameAsBefore(postRepository.findPostDetailById(postId), postBefore) },
            { assertSameAsBefore(userFollowRepository.findAllByFollowerIdOrderByCreatedAtDesc(followerId), followsBefore) },
        )
    }

    @Test
    @DisplayName("posts에 컬럼이 늘어도 글과 댓글의 작성자를 전과 같이 읽는다")
    fun readPostAndComment_postsColumnAdded_returnsSameResult() {
        // Given
        val post = savePostWithCategoryAndTag(userRepository.saveTestUser())
        val postId = post.id!!
        val commentId = commentRepository.save(Comment(content = "댓글", post = post, author = userRepository.saveTestUser())).id!!
        val postBefore = postRepository.findPostDetailById(postId)!!
        val commentBefore = commentRepository.findById(commentId).orElseThrow()

        // When
        addColumn("posts")

        // Then
        assertAll(
            { assertSameAsBefore(postRepository.findPostDetailById(postId), postBefore) },
            { assertSameAsBefore(commentRepository.findById(commentId).orElseThrow(), commentBefore) },
        )
    }

    @Test
    @DisplayName("links에 컬럼이 늘어도 링크의 태그를 전과 같이 읽는다")
    fun readLink_linksColumnAdded_returnsSameResult() {
        // Given
        val tag = tagRepository.save(Tag(name = "kotlin"))
        val linkId =
            linkRepository.save(
                Link(title = "링크", url = "https://example.com/link", summary = "요약", tags = mutableSetOf(tag)),
            ).id!!
        val linkBefore = linkRepository.findByIdWithTags(linkId)!!

        // When
        addColumn("links")

        // Then
        assertSameAsBefore(linkRepository.findByIdWithTags(linkId), linkBefore)
    }

    private fun savePostWithCategoryAndTag(author: User): Post {
        val category = categoryRepository.save(Category(user = author, name = "spring", path = "spring", depth = 1))
        val tag = tagRepository.save(Tag(name = "kotlin"))
        return postRepository.save(
            Post(title = "게시물", content = "본문", author = author, category = category, tags = mutableSetOf(tag)),
        )
    }

    private fun addColumn(tableName: String) {
        jdbcTemplate.execute("ALTER TABLE $tableName ADD COLUMN added_column TEXT")
    }

    private fun assertSameAsBefore(
        actual: Any?,
        before: Any,
    ) {
        assertThat(actual).usingRecursiveComparison().isEqualTo(before)
    }
}
