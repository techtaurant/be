package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.DuplicateKeyException
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("메시지 테이블 제약 통합 테스트")
class MessageConstraintIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var author: User
    private lateinit var postId: UUID
    private lateinit var linkId: UUID

    @BeforeEach
    fun saveMessageTargets() {
        author = userRepository.saveTestUser()
        postId = postRepository.save(Post(title = "게시물", content = "본문", author = author)).id!!
        linkId = linkRepository.save(Link(title = "링크", url = "https://example.com/link", summary = "요약")).id!!
    }

    @Test
    @DisplayName("종류마다 맞는 컬럼만 채운 메시지는 다섯 종류 모두 저장된다")
    fun insertMessage_matchingColumnsPerKind_savesAllKinds() {
        // When
        val messageId = insertMessage("MESSAGE", continuedContents = listOf("이어 쓴 문단"))
        insertMessage("POST", postId = postId)
        insertMessage("LINE", postId = postId)
        insertMessage("LINK", linkId = linkId)
        insertMessage("REPLY", parentMessageId = messageId, rootMessageId = messageId)

        // Then
        val savedKinds = jdbcTemplate.queryForList("SELECT kind::text FROM messages", String::class.java)
        assertThat(savedKinds).containsExactlyInAnyOrder("MESSAGE", "POST", "LINE", "LINK", "REPLY")
    }

    @Test
    @DisplayName("종류에 필요한 컬럼이 없거나 보통 메시지가 아닌데 이어 쓴 문단이 있으면 저장할 수 없다")
    fun insertMessage_columnsNotMatchingKind_violatesCheck() {
        // Given
        val messageId = insertMessage("MESSAGE")

        // When & Then
        assertAll(
            { assertCheckViolation("ck_messages_kind_columns") { insertMessage("POST") } },
            { assertCheckViolation("ck_messages_kind_columns") { insertMessage("LINE") } },
            { assertCheckViolation("ck_messages_kind_columns") { insertMessage("REPLY", rootMessageId = messageId) } },
            { assertCheckViolation("ck_messages_kind_columns") { insertMessage("LINK") } },
            {
                assertCheckViolation("ck_messages_continued_contents") {
                    insertMessage("LINK", linkId = linkId, continuedContents = listOf("이어 쓴 문단"))
                }
            },
        )
    }

    @Test
    @DisplayName("한 글의 대표 메시지는 하나만 저장되고 줄 댓글은 여러 개 저장된다")
    fun insertMessage_samePostTwice_rejectsOnlySecondRepresentative() {
        // Given
        insertMessage("POST", postId = postId)

        // When & Then
        assertThatThrownBy { insertMessage("POST", postId = postId) }
            .isInstanceOf(DuplicateKeyException::class.java)
            .hasMessageContaining("uk_messages_post_id_representative")

        // When
        val lineMessageIds = List(2) { insertMessage("LINE", postId = postId) }

        // Then
        val savedLineMessageIds =
            jdbcTemplate.queryForList("SELECT id FROM messages WHERE kind = 'LINE'", UUID::class.java)
        assertThat(savedLineMessageIds).containsExactlyInAnyOrderElementsOf(lineMessageIds)
    }

    @Test
    @DisplayName("글을 지우면 대표 메시지, 줄 댓글, 그 답글, 방 연결, 추천 기록이 함께 사라진다")
    fun deletePost_withConversation_deletesMessagesRoomsAndLikes() {
        // Given
        val tagId = tagRepository.save(Tag(name = "kotlin")).id!!
        val representativeMessageId = insertMessage("POST", postId = postId)
        val lineMessageId = insertMessage("LINE", postId = postId)
        val replyMessageId = insertMessage("REPLY", parentMessageId = lineMessageId, rootMessageId = lineMessageId)
        listOf(representativeMessageId, lineMessageId).forEach { insertMessageRoom(it, tagId) }
        listOf(representativeMessageId, lineMessageId, replyMessageId).forEach { insertMessageLike(it) }

        // When
        jdbcTemplate.update("DELETE FROM posts WHERE id = ?", postId)

        // Then
        assertAll(
            { assertThat(findRemainingMessageIds("messages", "id")).isEmpty() },
            { assertThat(findRemainingMessageIds("message_rooms", "message_id")).isEmpty() },
            { assertThat(findRemainingMessageIds("message_like_log", "message_id")).isEmpty() },
        )
    }

    @Test
    @DisplayName("메시지가 가리키는 링크는 지울 수 없다")
    fun deleteLink_referencedByMessage_violatesForeignKey() {
        // Given
        insertMessage("LINK", linkId = linkId)

        // When & Then
        assertThatThrownBy { jdbcTemplate.update("DELETE FROM links WHERE id = ?", linkId) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("messages_link_id_fkey")
    }

    private fun assertCheckViolation(
        constraintName: String,
        insert: () -> Unit,
    ) {
        assertThatThrownBy { insert() }
            .isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining(constraintName)
    }

    private fun insertMessage(
        kind: String,
        parentMessageId: UUID? = null,
        rootMessageId: UUID? = null,
        postId: UUID? = null,
        linkId: UUID? = null,
        continuedContents: List<String> = emptyList(),
    ): UUID {
        val messageId = UUID.randomUUID()
        jdbcTemplate.update(
            """
            INSERT INTO messages (
                id, kind, author_id, parent_message_id, root_message_id, post_id, link_id,
                content, continued_contents, search_text, created_at_utc, updated_at_utc
            )
            VALUES (?, ?::message_kind, ?, ?, ?, ?, ?, '본문', ?::text[], '본문', now(), now())
            """.trimIndent(),
            messageId,
            kind,
            author.id,
            parentMessageId,
            rootMessageId,
            postId,
            linkId,
            continuedContents.toTypedArray(),
        )
        return messageId
    }

    private fun insertMessageRoom(
        messageId: UUID,
        tagId: UUID,
    ) {
        jdbcTemplate.update(
            "INSERT INTO message_rooms (message_id, tag_id, position, created_at_utc) VALUES (?, ?, 0, now())",
            messageId,
            tagId,
        )
    }

    private fun insertMessageLike(messageId: UUID) {
        jdbcTemplate.update(
            """
            INSERT INTO message_like_log (id, message_id, user_id, is_liked, created_at_utc, updated_at_utc)
            VALUES (?, ?, ?, true, now(), now())
            """.trimIndent(),
            UUID.randomUUID(),
            messageId,
            author.id,
        )
    }

    private fun findRemainingMessageIds(
        tableName: String,
        messageIdColumn: String,
    ): List<UUID> = jdbcTemplate.queryForList("SELECT $messageIdColumn FROM $tableName", UUID::class.java)
}
