package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Messages.Companion.MESSAGES
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.jooq.Condition
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

@DisplayName("목록에서 볼 수 있는 메시지의 조건 통합 테스트")
class MessageConditionsIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var dsl: DSLContext

    private lateinit var viewer: User
    private lateinit var author: User
    private lateinit var bannedUser: User

    @BeforeEach
    fun saveUsers() {
        viewer = userRepository.saveTestUser()
        author = userRepository.saveTestUser()
        bannedUser = userRepository.saveTestUser()
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        // 내가 차단한 사람만 숨긴다. 나를 차단한 author의 메시지는 그대로 보여야 한다.
        userBanRepository.save(UserBan(user = author, bannedUser = viewer))
    }

    @Test
    @DisplayName("지운 메시지, 공개하지 않은 글의 대화, 차단한 사람의 메시지와 글의 대화, 답글을 빼며, 보는 사람이 없으면 차단은 보지 않는다")
    fun visibleRootMessage_variousMessages_keepsOnlyVisible() {
        // Given
        val messageId = saveMessage("보통 메시지")
        saveMessage("지운 메시지", deletedAt = Instant.now())
        saveMessage("차단한 사람의 메시지", author = bannedUser)
        saveMessage("답글", parentMessageId = messageId)
        val publishedPostId = savePost(author, PostStatusEnum.PUBLISHED)
        saveMessage("공개 글의 대표 메시지", postId = publishedPostId, kind = MessageKind.POST)
        saveMessage("공개 글의 줄 댓글", postId = publishedPostId)
        val ownPrivatePostId = savePost(viewer, PostStatusEnum.PRIVATE)
        saveMessage("내 비공개 글의 대표 메시지", author = viewer, postId = ownPrivatePostId, kind = MessageKind.POST)
        saveMessage("내 비공개 글의 줄 댓글", postId = ownPrivatePostId)
        saveMessage("임시 저장 글의 줄 댓글", postId = savePost(author, PostStatusEnum.DRAFT))
        saveMessage("차단한 사람의 글에 다른 사람이 단 줄 댓글", postId = savePost(bannedUser, PostStatusEnum.PUBLISHED))

        // When & Then
        val visibleToViewer = arrayOf("보통 메시지", "공개 글의 대표 메시지", "공개 글의 줄 댓글")
        assertThat(findContents(MessageConditions.visibleRootMessage(viewer.id))).containsExactlyInAnyOrder(*visibleToViewer)
        assertThat(findContents(MessageConditions.visibleRootMessage(viewerId = null)))
            .containsExactlyInAnyOrder(*visibleToViewer, "차단한 사람의 메시지", "차단한 사람의 글에 다른 사람이 단 줄 댓글")
    }

    @Test
    @DisplayName("답글의 조건은 그 행을 지웠는지와 쓴 사람만 보고, 별칭을 주면 맨 위 메시지의 조건과 한 조회에서 함께 쓴다")
    fun visibleReply_aloneOrWithRootMessage_checksOnlyGivenRow() {
        // Given
        val messageId = saveMessage("보통 메시지")
        saveMessage("답글", parentMessageId = messageId)
        saveMessage("지운 답글", parentMessageId = messageId, deletedAt = Instant.now())
        saveMessage("차단한 사람의 답글", author = bannedUser, parentMessageId = messageId)
        val hiddenMessageId = saveMessage("비공개 글의 줄 댓글", postId = savePost(author, PostStatusEnum.PRIVATE))
        saveMessage("비공개 글의 답글", parentMessageId = hiddenMessageId)
        val reply = MESSAGES.`as`("reply")
        val root = MESSAGES.`as`("root")

        // When
        val repliesInVisibleRoots =
            dsl.select(reply.CONTENT)
                .from(reply)
                .join(root).on(root.ID.eq(reply.ROOT_MESSAGE_ID))
                .where(MessageConditions.visibleReply(viewer.id, reply))
                .and(MessageConditions.visibleRootMessage(viewer.id, root))
                .fetch(reply.CONTENT)

        // Then
        val visibleToViewer = arrayOf("보통 메시지", "답글", "비공개 글의 줄 댓글", "비공개 글의 답글")
        assertThat(repliesInVisibleRoots).containsExactly("답글")
        assertThat(findContents(MessageConditions.visibleReply(viewer.id))).containsExactlyInAnyOrder(*visibleToViewer)
        assertThat(findContents(MessageConditions.visibleReply(viewerId = null)))
            .containsExactlyInAnyOrder(*visibleToViewer, "차단한 사람의 답글")
    }

    @Test
    @DisplayName("맨 위 메시지의 조건은 최신순 부분 색인을, 답글의 조건은 지우지 않은 행만 담은 부분 색인을 쓸 수 있다")
    fun conditions_partialIndexes_areUsable() {
        transactionTemplate.executeWithoutResult { transaction ->
            // Given
            transaction.setRollbackOnly()
            dsl.execute("SET LOCAL enable_seqscan = off")
            dsl.execute("CREATE INDEX idx_test_not_deleted ON messages (created_at_utc DESC, id DESC) WHERE deleted_at_utc IS NULL")

            // When & Then
            listOf(viewer.id, null).forEach { viewerId ->
                assertThat(explainLatest(MessageConditions.visibleReply(viewerId))).contains("idx_test_not_deleted")
            }
            dsl.execute("DROP INDEX idx_test_not_deleted")
            listOf(viewer.id, null).forEach { viewerId ->
                assertThat(explainLatest(MessageConditions.visibleRootMessage(viewerId))).contains("idx_messages_root_created_at_utc")
            }
        }
    }

    private fun explainLatest(condition: Condition): String {
        val latestMessages =
            dsl.select(MESSAGES.ID).from(MESSAGES).where(condition).orderBy(MESSAGES.CREATED_AT_UTC.desc(), MESSAGES.ID.desc()).limit(20)
        return dsl.explain(latestMessages).plan()
    }

    private fun findContents(condition: Condition): List<String?> =
        dsl.select(MESSAGES.CONTENT).from(MESSAGES).where(condition).fetch(MESSAGES.CONTENT)

    private fun savePost(
        author: User,
        status: PostStatusEnum,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = author, status = status)).id!!

    // 부모를 정하면 맨 위 메시지에 바로 단 답글이 되고, 글만 정하면 줄 댓글이 된다.
    private fun saveMessage(
        content: String,
        author: User = this.author,
        parentMessageId: UUID? = null,
        postId: UUID? = null,
        deletedAt: Instant? = null,
        kind: MessageKind =
            when {
                parentMessageId != null -> MessageKind.REPLY
                postId != null -> MessageKind.LINE
                else -> MessageKind.MESSAGE
            },
    ): UUID {
        val message =
            Message(
                kind = kind,
                authorId = author.id!!,
                content = content,
                parentMessageId = parentMessageId,
                rootMessageId = parentMessageId,
                postId = postId,
                deletedAt = deletedAt,
            )
        return messageRepository.saveRootMessage(message, emptyList()).id!!
    }
}
