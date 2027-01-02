package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.message.application.MessageLikeLogService
import com.techtaurant.mainserver.message.application.MessageRepostService
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.message.requestWhileLocked
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.PostLikeLog
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("회사 계정 삭제와 다른 사람의 글 삭제가 겹칠 때의 통합 테스트")
class CompanyDeletionPostDeletionIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postLikeLogRepository: PostLikeLogRepository

    @Autowired
    private lateinit var messageLikeLogService: MessageLikeLogService

    @Autowired
    private lateinit var messageRepostService: MessageRepostService

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val company by lazy { userRepository.save(userRepository.saveTestUser().also { it.role = UserRole.COMPANY }) }
    private val admin by lazy { userRepository.save(userRepository.saveTestUser().also { it.role = UserRole.ADMIN }) }
    private val author by lazy { userRepository.saveTestUser() }
    private val post by lazy { postRepository.save(Post(title = "글", content = "본문", author = author)) }

    // 회사 삭제는 맨 위 메시지를 id 순서로 잠근다.
    private val firstLockedId = UUID(0, 1)
    private val heldId = UUID(0, 2)
    private val lastLockedId = UUID(0, 3)

    @Test
    @DisplayName("회사를 지우는 중에 회사가 추천하고 답글만 단 글을 지워도 둘 다 성공한다")
    fun deletePost_likedAndRepliedByCompany_bothSucceed() {
        // Given
        insertRootMessage(firstLockedId, author, post.id)
        jdbcTemplate.insertTestMessage(company, parentMessageId = firstLockedId)
        postLikeLogRepository.save(PostLikeLog(post = post, user = company, isLiked = true))

        // When & Then
        assertBothDeletedWhileOverlapping()
    }

    @Test
    @DisplayName("회사를 지우는 중에 회사가 줄 댓글 여러 곳에 답글을 단 글을 지워도 둘 다 성공한다")
    fun deletePost_severalLinesRepliedByCompany_bothSucceed() {
        // Given
        // 글 삭제의 CASCADE는 저장된 순서로 메시지를 잠그므로 id 순서와 반대로 저장한다.
        listOf(lastLockedId, firstLockedId).forEach { lineId ->
            insertRootMessage(lineId, author, post.id)
            jdbcTemplate.insertTestMessage(company, parentMessageId = lineId)
        }

        // When & Then
        assertBothDeletedWhileOverlapping()
    }

    @Test
    @DisplayName("회사를 지우는 중에 회사가 추천하고 리포스트한 줄 댓글이 있는 글을 지워도 둘 다 성공한다")
    fun deletePost_lineLikedAndRepostedByCompany_bothSucceed() {
        // Given
        // PostgreSQL은 한 트랜잭션에서 같은 행을 두 번째로 고치면 외래 키를 다시 검사해 글 행을 잠근다.
        insertRootMessage(firstLockedId, author, post.id)
        messageLikeLogService.recordLike(firstLockedId, company.id!!, LikeStatus.LIKE)
        messageRepostService.repost(firstLockedId, company.id!!)

        // When & Then
        assertBothDeletedWhileOverlapping()
    }

    // 회사 삭제를 메시지를 잠그는 도중에 멈춰 두고 글 삭제를 보낸 뒤 풀어 준다.
    private fun assertBothDeletedWhileOverlapping() {
        insertRootMessage(heldId, company)

        val (companyResponse, postResponse) =
            jdbcTemplate.requestWhileLocked(
                "SELECT id FROM messages WHERE id = '$heldId' FOR UPDATE",
                { jwtTokenProvider.requestAs(admin).delete("/admin/companies/{companyUserId}", company.id).then() },
                { jwtTokenProvider.requestAs(author).delete("/api/posts/{postId}", post.id).then() },
            )

        companyResponse.statusCode(HttpStatus.NO_CONTENT.value())
        postResponse.statusCode(HttpStatus.NO_CONTENT.value())
    }

    private fun insertRootMessage(
        messageId: UUID,
        writer: User,
        postId: UUID? = null,
    ) {
        jdbcTemplate.update(
            """
            INSERT INTO messages (id, kind, author_id, post_id, content, search_text, created_at_utc, updated_at_utc)
            VALUES (?, ?::message_kind, ?, ?, '본문', '본문', now(), now())
            """.trimIndent(),
            messageId,
            if (postId == null) "MESSAGE" else "LINE",
            writer.id,
            postId,
        )
    }
}
