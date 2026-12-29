package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.dto.MessageThreadResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import java.time.Instant
import java.util.UUID

@DisplayName("답글 묶음 조립 통합 테스트")
class MessageThreadAssemblerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageThreadAssembler: MessageThreadAssembler

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val author by lazy { userRepository.saveTestUser() }
    private var savedReplyCount = 0L

    @Test
    @DisplayName("1단 답글 앞 2개와 그 답글마다 깊이와 상관없이 아래 답글 앞 2개를 담고, 펼칠 답글을 넘기면 그 답글까지 빠짐없이 담는다")
    fun assemble_revealedReply_returnsPreviewOrEveryReplyUntilIt() {
        // Given
        val messageId = saveMessage()
        val replyIds = saveConversation(messageId)
        val otherMessageId = saveMessage()
        val otherReplyIds = (1..3).map { saveReply(otherMessageId, "다른 대화 $it") }

        // When & Then
        val (thread) = assemble(messageId)
        assertThat(thread.message.id).isEqualTo(messageId)
        assertThat(contentsOf(thread)).containsExactly("A", "A-1", "A-1-가", "B")
        assertThat(thread.directReplyCount).isEqualTo(5)

        val (revealedThread, otherThread) = assemble(messageId, otherMessageId, revealedReplyId = replyIds["E"])
        assertThat(contentsOf(revealedThread)).containsExactly("A", "A-1", "A-1-가", "A-2", "A-3", "B", "C", "D", "E")
        assertThat(revealedThread.directReplyCount).isEqualTo(5)
        assertThat(contentsOf(otherThread)).containsExactly("다른 대화 1", "다른 대화 2")

        assertThat(contentsOf(assemble(messageId, revealedReplyId = replyIds["A-2"]).single()))
            .containsExactly("A", "A-1", "A-1-가", "A-2", "B")
        assertThat(assemble(messageId, revealedReplyId = otherReplyIds.last())).containsExactly(thread)
    }

    @Test
    @DisplayName("지운 답글과 그 아래 답글은 빠지고 다음 답글이 자리를 채우며, 1단 답글의 수에서도 빠지고 펼칠 답글로 넘겨도 펼치지 않는다")
    fun assemble_deletedReply_excludesItAndRepliesBelow() {
        // Given
        val messageId = saveMessage()
        val replyIds = saveConversation(messageId)
        val deletedReplyId = saveReply(messageId, "지운 1단 답글", minute = -1, deletedAt = Instant.now())
        val belowDeletedReplyId = saveReply(messageId, "지운 답글의 아래", parentMessageId = deletedReplyId)
        val deletedLastReplyId = saveReply(messageId, "지운 마지막 답글", deletedAt = Instant.now())
        saveReply(messageId, "지운 A의 아래", parentMessageId = replyIds.getValue("A"), minute = -1, deletedAt = Instant.now())

        // When & Then
        val (thread) = assemble(messageId)
        assertThat(contentsOf(thread)).containsExactly("A", "A-1", "A-1-가", "B")
        assertThat(thread.directReplyCount).isEqualTo(5)
        listOf(belowDeletedReplyId, deletedLastReplyId).forEach { hiddenReplyId ->
            assertThat(assemble(messageId, revealedReplyId = hiddenReplyId)).containsExactly(thread)
        }
    }

    @Test
    @DisplayName("차단한 사람의 답글은 가려진 채 자리를 차지하고 1단 답글의 수에도 들어간다")
    fun assemble_replyOfBannedUser_keepsMaskedReplyInPlace() {
        // Given
        val (viewer, bannedUser) = List(2) { userRepository.saveTestUser() }
        userBanRepository.save(UserBan(user = viewer, bannedUser = bannedUser))
        val messageId = saveMessage()
        val bannedReplyId = saveReply(messageId, "가릴 글자", author = bannedUser)
        saveReply(messageId, "가려진 답글의 아래", parentMessageId = bannedReplyId)
        (1..2).forEach { saveReply(messageId, "답글 $it") }

        // When
        val (thread) = messageThreadAssembler.assemble(listOf(messageId), viewer.id)

        // Then
        assertThat(contentsOf(thread)).containsExactly("", "가려진 답글의 아래", "답글 1")
        assertThat(thread.replies.map { it.isBanned }).containsExactly(true, false, false)
        assertThat(thread.directReplyCount).isEqualTo(3)
    }

    @Test
    @DisplayName("펼칠 답글까지와 앞 답글을 합쳐 100개를 넘으면 대화 순서로 앞 100개만 담는다")
    fun assemble_moreThanHundredReplies_returnsFirstHundred() {
        // Given
        val messageId = saveMessage()
        val firstReplyId = saveReply(messageId, "A")
        val replyIdsBelowFirst = (1..100).map { saveReply(messageId, "A-$it", parentMessageId = firstReplyId) }
        val secondReplyId = saveReply(messageId, "B")
        (1..2).forEach { saveReply(messageId, "B-$it", parentMessageId = secondReplyId) }

        // When
        val (threadUntilLast) = assemble(messageId, revealedReplyId = replyIdsBelowFirst.last())
        val (threadUntil98th) = assemble(messageId, revealedReplyId = replyIdsBelowFirst[96])

        // Then
        assertThat(contentsOf(threadUntilLast)).isEqualTo(listOf("A") + (1..99).map { "A-$it" })
        assertThat(contentsOf(threadUntil98th)).isEqualTo(listOf("A") + (1..97).map { "A-$it" } + listOf("B", "B-1"))
    }

    @Test
    @DisplayName("비공개 글의 대표 메시지도 걸러내지 않고 넘긴 순서대로 돌려주며, 없는 id만 빠진다")
    fun assemble_privatePostAndUnknownId_keepsGivenOrder() {
        // Given
        val privatePost = Post(title = "글", content = "본문", author = author, status = PostStatusEnum.PRIVATE)
        val privatePostMessageId = saveMessage(MessageKind.POST, postRepository.save(privatePost).id)
        val (firstMessageId, lastMessageId) = List(2) { saveMessage() }

        // When
        val threads = assemble(lastMessageId, UUID.randomUUID(), privatePostMessageId, firstMessageId)

        // Then
        assertThat(threads.map { it.message.id }).containsExactly(lastMessageId, privatePostMessageId, firstMessageId)
        assertThat(threads.map { it.replies.size to it.directReplyCount }).containsOnly(0 to 0)
        assertThat(assemble()).isEmpty()
    }

    @Test
    @DisplayName("대화가 1개여도 20개여도 SQL 수가 같다")
    fun assemble_moreMessages_keepsStatementCount() {
        // Given
        val viewer = userRepository.saveTestUser()
        val messageIds = List(20) { saveMessage().also { saveConversation(it) } }

        // When
        val statementCounts =
            listOf(1, 20).map { messageCount ->
                sqlStatementCounter.countStatements {
                    val threads = messageThreadAssembler.assemble(messageIds.take(messageCount), viewer.id)
                    assertThat(threads.map { it.replies.size }).isEqualTo(List(messageCount) { 4 })
                }
            }

        // Then
        assertThat(statementCounts.first()).isPositive().isEqualTo(statementCounts.last())
    }

    private fun assemble(
        vararg messageIds: UUID,
        revealedReplyId: UUID? = null,
    ): List<MessageThreadResponse> = messageThreadAssembler.assemble(messageIds.toList(), viewerId = null, revealedReplyId)

    private fun contentsOf(thread: MessageThreadResponse): List<String> = thread.replies.map { it.content }

    private fun saveMessage(
        kind: MessageKind = MessageKind.MESSAGE,
        postId: UUID? = null,
    ): UUID = messageRepository.saveRootMessage(Message(kind, author.id!!, "본문", postId = postId), emptyList()).id!!

    // 대화 순서는 A, A-1, A-1-가, A-2, A-3, B, C, D, E다. 쓴 시각의 순서와 다르다.
    private fun saveConversation(messageId: UUID): Map<String, UUID> {
        val replyIds = listOf("A", "B", "C", "D", "E").associateWith { saveReply(messageId, it) }.toMutableMap()
        listOf("A-1" to "A", "A-2" to "A", "A-3" to "A", "A-1-가" to "A-1").forEach { (content, parent) ->
            replyIds[content] = saveReply(messageId, content, parentMessageId = replyIds.getValue(parent))
        }
        return replyIds
    }

    // 시각을 정하지 않으면 저장한 순서대로 1분씩 늦은 답글이 된다.
    private fun saveReply(
        messageId: UUID,
        content: String,
        author: User = this.author,
        parentMessageId: UUID = messageId,
        minute: Long = savedReplyCount++,
        deletedAt: Instant? = null,
    ): UUID {
        val reply =
            Message(
                kind = MessageKind.REPLY,
                authorId = author.id!!,
                content = content,
                parentMessageId = parentMessageId,
                rootMessageId = messageId,
                deletedAt = deletedAt,
                createdAt = Instant.parse("2026-12-01T10:00:00Z").plusSeconds(minute * 60),
            )
        return messageRepository.saveReply(reply).id!!
    }
}
