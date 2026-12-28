package com.techtaurant.mainserver.message.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.message.application.MessageAccessService
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowableOfType
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("글에 속한 대화를 볼 수 있는 사람 통합 테스트")
class MessagePostAccessIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageAccessService: MessageAccessService

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val author by lazy { userRepository.saveTestUser() }
    private val coauthor by lazy { userRepository.saveTestUser() }
    private val commenter by lazy { userRepository.saveTestUser() }
    private val otherUser by lazy { userRepository.saveTestUser() }

    @ParameterizedTest
    @EnumSource(PostStatusEnum::class, names = ["PRIVATE", "DRAFT"])
    @DisplayName("비공개이거나 임시 저장인 글의 대화는 글의 작성자와 공동 저자만 읽고, 댓글을 쓴 사람에게도 없는 메시지와 똑같이 보인다")
    fun getMessage_postNotPublished_returnsMessageOnlyToWriters(postStatus: PostStatusEnum) {
        // Given
        val post = savePost()
        val messageIds = saveConversations(post)
        changeStatus(post, postStatus)

        // When
        val unknownMessageBody = assertNotFound(getMessage(UUID.randomUUID(), viewer = null))
        val hiddenMessageBodies =
            listOf(commenter, otherUser, null).flatMap { viewer -> messageIds.map { assertNotFound(getMessage(it, viewer)) } }

        // Then
        assertThat(hiddenMessageBodies).containsOnly(unknownMessageBody)
        listOf(author, coauthor).forEach { viewer -> messageIds.forEach { assertFound(it, viewer) } }
    }

    @Test
    @DisplayName("비공개로 바꾼 글을 다시 공개하면 누구나 그 대화를 다시 읽는다")
    fun getMessage_postPublishedAgain_returnsMessageToEveryone() {
        // Given
        val post = savePost()
        val messageIds = saveConversations(post)
        changeStatus(post, PostStatusEnum.PRIVATE)
        messageIds.forEach { assertNotFound(getMessage(it, otherUser)) }

        // When
        changeStatus(post, PostStatusEnum.PUBLISHED)

        // Then
        listOf(author, coauthor, commenter, otherUser, null).forEach { viewer -> messageIds.forEach { assertFound(it, viewer) } }
    }

    @Test
    @DisplayName("답글과 추천이 먼저 부르는 확인 함수도 비공개 글의 대화를 다른 사람에게는 없는 메시지로 답한다")
    fun getAccessibleMessage_privatePost_throwsNotFoundToOthers() {
        // Given
        val post = savePost()
        val messageIds = saveConversations(post)
        changeStatus(post, PostStatusEnum.PRIVATE)

        // When
        val statuses =
            listOf(commenter.id, otherUser.id, null).flatMap { viewerId ->
                messageIds.map { messageId ->
                    catchThrowableOfType(
                        ApiException::class.java,
                    ) { messageAccessService.getAccessibleMessage(messageId, viewerId) }?.status
                }
            }

        // Then
        assertThat(statuses).containsOnly(MessageStatus.MESSAGE_NOT_FOUND)
        assertThat(messageIds.map { messageAccessService.getAccessibleMessage(it, coauthor.id).id }).isEqualTo(messageIds)
    }

    @Test
    @DisplayName("지운 대표 메시지와 그 답글은 글을 볼 수 있는 사람에게만 410이고, 나머지에게는 없는 메시지다")
    fun getMessage_deletedMessageOfPost_returnsGoneOnlyToPostReaders() {
        // Given
        val post = savePost()
        val deletedMessageIds = saveConversations(post).take(3)
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", deletedMessageIds.first())
        val writers = listOf(author, coauthor)
        val others = listOf(commenter, otherUser, null)

        // When & Then
        deletedMessageIds.forEach { messageId ->
            (writers + others).forEach { assertError(getMessage(messageId, it), MessageStatus.MESSAGE_ALREADY_DELETED) }
        }
        changeStatus(post, PostStatusEnum.PRIVATE)
        deletedMessageIds.forEach { messageId ->
            writers.forEach { assertError(getMessage(messageId, it), MessageStatus.MESSAGE_ALREADY_DELETED) }
            others.forEach { assertNotFound(getMessage(messageId, it)) }
        }
    }

    @Test
    @DisplayName("내가 차단한 사람의 글에 달린 대화는 다른 사람이 썼어도, 내가 그 글의 공동 저자여도 없는 메시지이고, 차단하지 않은 사람은 공개 글의 대화를 읽는다")
    fun getMessage_postOfBannedUser_returnsNotFoundEvenToCoauthor() {
        // Given
        val viewer = userRepository.saveTestUser()
        listOf(viewer, coauthor).forEach { userBanRepository.save(UserBan(user = it, bannedUser = author)) }
        val post = savePost()
        val messageIds = saveConversations(post)

        // When & Then
        listOf(otherUser, null).forEach { reader -> messageIds.forEach { assertFound(it, reader) } }
        listOf(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE).forEach { postStatus ->
            changeStatus(post, postStatus)
            listOf(viewer, coauthor).forEach { banner -> messageIds.forEach { assertNotFound(getMessage(it, banner)) } }
        }
    }

    private fun savePost(): Post =
        postRepository.save(Post(title = "글", content = "본문", author = author)).also {
            postCoauthorRepository.saveCoauthors(it.id!!, listOf(coauthor.id!!))
        }

    private fun changeStatus(
        post: Post,
        status: PostStatusEnum,
    ) {
        postRepository.save(post.apply { this.status = status })
    }

    // 대표 메시지와 줄 댓글, 그리고 각각의 답글과 답글의 답글이다. 답글의 행에는 글의 id가 없다.
    private fun saveConversations(post: Post): List<UUID> =
        listOf(MessageKind.POST to author, MessageKind.LINE to commenter).flatMap { (kind, writer) ->
            val message = Message(kind = kind, authorId = writer.id!!, content = "본문", postId = post.id)
            val messageId = messageRepository.saveRootMessage(message, tagIds = emptyList()).id!!
            val replyId = jdbcTemplate.insertTestMessage(commenter, parentMessageId = messageId)
            listOf(messageId, replyId, jdbcTemplate.insertTestMessage(commenter, parentMessageId = replyId, rootMessageId = messageId))
        }

    private fun getMessage(
        messageId: UUID,
        viewer: User?,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).get("/open-api/messages/{messageId}", messageId).then()

    private fun assertFound(
        messageId: UUID,
        viewer: User?,
    ) {
        getMessage(messageId, viewer).statusCode(HttpStatus.OK.value()).body("data.id", equalTo(messageId.toString()))
    }

    private fun assertNotFound(response: ValidatableResponse): String = assertError(response, MessageStatus.MESSAGE_NOT_FOUND)

    private fun assertError(
        response: ValidatableResponse,
        status: MessageStatus,
    ): String =
        response
            .statusCode(status.getHttpStatusCode())
            .body("status", equalTo(status.getCustomStatusCode()))
            .extract()
            .asString()
}
