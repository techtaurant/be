package com.techtaurant.mainserver.agent.application

import com.techtaurant.mainserver.agent.enums.AgentTokenScope
import com.techtaurant.mainserver.agent.infrastructure.out.ReviewDraftRepository
import com.techtaurant.mainserver.agent.mcp.AuthenticatedAgentToken
import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.agent.saveTestAgentToken
import com.techtaurant.mainserver.agent.saveTestReviewDraft
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("검토 초안 저장")
class ReviewDraftWriteServiceIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var users: UserRepository

    @Autowired private lateinit var tags: TagRepository

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var writer: ReviewDraftWriteService

    @Autowired private lateinit var drafts: ReviewDraftRepository

    private val operator by lazy { users.saveTestUser() }
    private val agent by lazy { users.saveTestAgent(jdbc, operator) }

    @Test
    @DisplayName("에이전트의 초안과 처음 고른 순서의 태그만 저장하고 글과 방은 만들지 않는다")
    fun createDraft_agentWithNewTags_savesPendingDraftAndOrderedTags() {
        // Given
        val token = tokenFor(agent)

        // When
        val id = writer.createDraft(token, "제목", "**본문**", listOf(" Zeta ", "Alpha", "#Mid", "#zeta"), "부제", "개발/언어")

        // Then
        assertThat(id).isNotNull()
        val row =
            jdbc.queryForMap(
                """
                SELECT id, author_user_id, agent_token_id, status::text AS state, title, content, subtitle, category_path
                FROM review_drafts
                """.trimIndent(),
            )
        assertThat(row)
            .containsEntry("id", id).containsEntry("author_user_id", agent.id)
            .containsEntry("agent_token_id", token.tokenId)
            .containsEntry("state", "PENDING").containsEntry("title", "제목").containsEntry("content", "**본문**")
            .containsEntry("subtitle", "부제").containsEntry("category_path", "개발/언어")
        assertThat(tagNames(id)).containsExactly("Zeta", "Alpha", "Mid")
        val positions = jdbc.queryForList("SELECT position FROM review_draft_tags ORDER BY position", Int::class.java)
        assertThat(positions).containsExactly(0, 1, 2)
        assertThat(jdbc.queryForList("SELECT id FROM posts")).isEmpty()
        assertThat(jdbc.queryForList("SELECT id FROM tags")).isEmpty()
    }

    @Test
    @DisplayName("제목·부제·본문·카테고리 경로가 각각 코드 포인트 상한과 같으면 원문 그대로 저장한다")
    fun createDraft_atCodePointLimits_savesAllFields() {
        // Given
        val token = tokenFor(operator)
        val title = "📝".repeat(200)
        val subtitle = "🌿".repeat(200)
        val content = "📖".repeat(100_000)
        val category = categoryPathOfLength(500)

        // When
        val id = writer.createDraft(token, title, content, listOf("Kotlin"), subtitle, category)

        // Then
        val row = jdbc.queryForMap("SELECT title, subtitle, content, category_path FROM review_drafts WHERE id = ?", id)
        assertThat(row)
            .containsEntry("title", title).containsEntry("subtitle", subtitle)
            .containsEntry("content", content).containsEntry("category_path", category)
    }

    @ParameterizedTest
    @ValueSource(strings = ["title", "subtitle", "content", "categoryPath"])
    @DisplayName("한 필드라도 코드 포인트 상한을 한 글자 넘으면 초안과 태그를 저장하지 않는다")
    fun createDraft_overCodePointLimit_rejectsWithoutSaving(field: String) {
        // Given
        val token = tokenFor(operator)
        val title = if (field == "title") "📝".repeat(201) else "제목"
        val subtitle = if (field == "subtitle") "🌿".repeat(201) else "부제"
        val content = if (field == "content") "📖".repeat(100_001) else "본문"
        val category = if (field == "categoryPath") categoryPathOfLength(501) else "개발"

        // When
        val error = assertThrows<ApiException> { writer.createDraft(token, title, content, listOf("Kotlin"), subtitle, category) }

        // Then
        assertThat(error.status.getCustomStatusCode()).isEqualTo(400)
        assertCounts(0)
    }

    @ParameterizedTest
    @CsvSource(
        "' ',본문,개발,태그,2008",
        "제목,' ',개발,태그,2009",
        "제목,본문,1/2/3/4/5/6,태그,2002",
        "제목,본문,1234567890123456789012345678901,태그,400",
        "제목,본문,개발,'#',400",
        "제목,본문,개발,123456789012345678901234567890123456789012345678901,2015",
    )
    @DisplayName("제목·본문·카테고리·태그가 규칙에 맞지 않으면 초안과 태그를 저장하지 않는다")
    fun createDraft_invalidInput_rejectsWithoutSaving(
        title: String,
        content: String,
        category: String,
        tag: String,
        status: Int,
    ) {
        // Given
        val token = tokenFor(operator)

        // When
        val error = assertThrows<ApiException> { writer.createDraft(token, title, content, listOf(tag), categoryPath = category) }

        // Then
        assertThat(error.status.getCustomStatusCode()).isEqualTo(status)
        assertCounts(0)
    }

    @Test
    @DisplayName("방을 제한한 토큰도 선택한 태그가 모두 허용된 방의 이름이면 저장한다")
    fun createDraft_allRoomsAllowed_acceptsNormalizedNames() {
        // Given
        val rooms = setOf(tags.saveTestRoom("Kotlin").id!!, tags.saveTestRoom("Java").id!!)
        val token = tokenFor(agent, rooms)

        // When
        val id = writer.createDraft(token, "제목", "본문", listOf(" #kOtLiN ", "JAVA", "java"))

        // Then
        assertThat(id).isNotNull()
        assertThat(tagNames(id)).containsExactly("kOtLiN", "JAVA")
    }

    @ParameterizedTest
    @ValueSource(strings = [" #kotlin ,Java", " #kotlin ,Rust", "Rust"])
    @DisplayName("다른 방이나 아직 없는 태그가 하나라도 있으면 초안과 태그를 모두 거절한다")
    fun createDraft_unavailableRoom_rejectsWithoutSaving(names: String) {
        // Given
        val token = tokenFor(agent, setOf(tags.saveTestRoom("Kotlin").id!!))
        tags.saveTestRoom("Java")

        // When
        val error = assertThrows<ApiException> { writer.createDraft(token, "제목", "본문", names.split(',')) }

        // Then
        assertThat(error.status.getCustomStatusCode()).isEqualTo(13022)
        assertCounts(0)
        assertThat(jdbc.queryForList("SELECT name FROM tags", String::class.java)).containsExactlyInAnyOrder("Kotlin", "Java")
    }

    @Test
    @DisplayName("다른 계정과 처리한 초안은 제외하고 같은 계정의 여러 토큰이 올린 대기 초안만 20개까지 받는다")
    fun createDraft_twentyPendingForAccount_rejectsOnlyNextDraft() {
        // Given
        val token = tokenFor(agent)
        val rejected = drafts.saveTestReviewDraft(token)
        jdbc.update(
            "UPDATE review_drafts SET status = 'REJECTED', reject_reason = '보완', resolved_at_utc = now() WHERE id = ?",
            rejected,
        )
        drafts.saveTestReviewDraft(tokenFor(operator))
        repeat(19) { drafts.saveTestReviewDraft(token) }
        assertThat(writer.createDraft(tokenFor(agent), "스무 번째", "본문", listOf("Kotlin"))).isNotNull()

        // When
        val error = assertThrows<ApiException> { writer.createDraft(token, "추가", "본문", listOf("새 태그")) }

        // Then
        assertThat(error.status.getCustomStatusCode()).isEqualTo(13032)
        assertCounts(22)
        val pending =
            jdbc.queryForObject(
                "SELECT count(*) FROM review_drafts WHERE author_user_id = ? AND status = 'PENDING'",
                Int::class.java,
                agent.id,
            )
        assertThat(pending).isEqualTo(20)
    }

    @Test
    @DisplayName("두 번째 태그를 저장할 수 없으면 새 초안과 그 태그만 되돌린다")
    fun createDraft_tagInsertFails_keepsOnlyExistingDraft() {
        // Given
        val token = tokenFor(agent)
        val previous = drafts.saveTestReviewDraft(token)
        jdbc.execute("ALTER TABLE review_draft_tags ADD CONSTRAINT reject_second_tag CHECK (position <> 1)")
        try {
            // When
            val error = catchThrowable { writer.createDraft(token, "추가", "본문", listOf("Java", "Rust")) }

            // Then
            assertThat(error).hasStackTraceContaining("reject_second_tag")
            assertCounts(1)
            assertThat(jdbc.queryForObject("SELECT id FROM review_drafts", UUID::class.java)).isEqualTo(previous)
            assertThat(jdbc.queryForObject("SELECT name FROM review_draft_tags", String::class.java)).isEqualTo("Kotlin")
        } finally {
            jdbc.execute("ALTER TABLE review_draft_tags DROP CONSTRAINT reject_second_tag")
        }
    }

    private fun categoryPathOfLength(length: Int) = "💡" + "/".repeat(length - 2) + "글"

    private fun tokenFor(
        account: User,
        rooms: Set<UUID>? = null,
    ) = AuthenticatedAgentToken(
        jdbc.saveTestAgentToken(account, canRead = false, canDraft = true),
        account.id!!,
        setOf(AgentTokenScope.DRAFT),
        rooms,
    )

    private fun tagNames(id: UUID?) =
        jdbc.queryForList("SELECT name FROM review_draft_tags WHERE review_draft_id = ? ORDER BY position", String::class.java, id)

    private fun assertCounts(expected: Int) {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM review_drafts", Int::class.java)).isEqualTo(expected)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM review_draft_tags", Int::class.java)).isEqualTo(expected)
    }
}
