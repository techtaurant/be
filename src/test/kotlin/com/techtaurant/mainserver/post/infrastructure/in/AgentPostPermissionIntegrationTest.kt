package com.techtaurant.mainserver.post.infrastructure.`in`

import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.saveTestRoomMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.util.UUID

@DisplayName("운영자의 에이전트 글 수정·삭제 권한 통합 테스트")
class AgentPostPermissionIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var userRepository: UserRepository

    @Autowired private lateinit var postRepository: PostRepository

    @Autowired private lateinit var messageRepository: MessageRepository

    @Autowired private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired private lateinit var jdbc: JdbcTemplate

    @Autowired private lateinit var sqlStatementCounter: SqlStatementCounter

    private lateinit var operator: User
    private lateinit var agent: User

    @BeforeEach
    fun saveAccounts() {
        operator = userRepository.saveTestUser()
        agent = userRepository.saveTestAgent(jdbc, operator)
    }

    @Test
    @DisplayName("공개 글 상세에서 에이전트 작성자와 사람 작성자를 구별하고 운영자 ID는 공개하지 않는다")
    fun getPostDetail_agentAndHumanAuthors_returnsAgentFlag() {
        // Given
        val agentPost = savePost(agent)
        val humanPost = savePost(operator)

        // When
        val agentAuthor = getPost(null, agentPost).then().statusCode(200).extract().path<Map<String, Any?>>("data.author")
        val humanAuthor = getPost(null, humanPost).then().statusCode(200).extract().path<Map<String, Any?>>("data.author")

        // Then
        assertAll(
            { assertThat(agentAuthor).doesNotContainKey("operatorUserId").containsEntry("isAgent", true) },
            { assertThat(humanAuthor).doesNotContainKey("operatorUserId").containsEntry("isAgent", false) },
        )
    }

    @Test
    @DisplayName("운영자에게는 자기 에이전트의 공개 글 상세와 목록 모두 수정·삭제 권한이 표시된다")
    fun getPost_agentOperator_canEditAndDeleteInDetailAndList() {
        // Given
        val postId = savePost(agent)

        // When
        val detail = getPost(operator, postId)
        val list = getPosts(operator)

        // Then
        assertPermissions(detail, list, postId, allowed = true)
    }

    @Test
    @DisplayName("운영자가 제목과 본문을 고치고 카테고리를 지정해도 글과 카테고리의 주인은 에이전트다")
    fun updatePost_agentOperator_savesChangesUnderAgent() {
        // Given
        val postId = savePost(agent)
        val changes = mapOf("title" to "고친 제목", "content" to "고친 본문", "categoryPath" to "Kotlin")

        // When
        val response = updatePost(operator, postId, changes)

        // Then
        response.then().statusCode(200)
        val row =
            jdbc.queryForMap(
                """
                SELECT p.title, p.content, p.author_id, c.path, c.user_id
                FROM posts p JOIN categories c ON c.id = p.category_id
                WHERE p.id = ?
                """.trimIndent(),
                postId,
            )
        assertThat(row).containsEntry("title", "고친 제목").containsEntry("content", "고친 본문")
            .containsEntry("author_id", agent.id).containsEntry("path", "Kotlin").containsEntry("user_id", agent.id)
    }

    @Test
    @DisplayName("운영자가 자기 에이전트의 글을 삭제하면 글이 사라지고 관리자 삭제 알림은 생기지 않는다")
    fun deletePost_agentOperator_deletesWithoutAdminNotification() {
        // Given
        val postId = savePost(agent)

        // When
        val response = deletePost(operator, postId)

        // Then
        response.then().statusCode(204)
        assertThat(postRepository.existsById(postId)).isFalse()
        assertThat(jdbc.queryForList("SELECT id FROM notifications WHERE type = 'CONTENT_DELETED_BY_ADMIN'")).isEmpty()
    }

    @Test
    @DisplayName("운영자가 자기 에이전트의 글을 비공개로 바꾸면 상세와 편집 화면에서 열 수 있지만 목록에서는 빠진다")
    fun updatePost_operatorMakesPostPrivate_visibleOnlyToOperator() {
        // Given
        val postId = savePost(agent)
        val other = userRepository.saveTestUser()

        // When
        val response = updatePost(operator, postId, mapOf("status" to "PRIVATE"))

        // Then
        response.then().statusCode(200)
        getPost(operator, postId).then().statusCode(200).body("data.id", equalTo(postId.toString())).body("data.status", equalTo("PRIVATE"))
        getDraftDetail(operator, postId).then().statusCode(200).body("data.id", equalTo(postId.toString()))
        getPosts(operator).then().statusCode(200).body("data.content", hasSize<Any>(0))
        getPost(other, postId).assertError(404, 2001)
    }

    @Test
    @DisplayName("운영자는 자기 에이전트의 비공개 글에 달린 대화를 읽을 수 있다")
    fun getMessage_privateAgentPost_visibleToOperator() {
        // Given
        val postId = savePost(agent, PostStatusEnum.PRIVATE)
        val messageId = saveConversation(postId)

        // When
        val response = getMessage(operator, messageId)

        // Then
        response.then().statusCode(200).body("data.id", equalTo(messageId.toString()))
    }

    @Test
    @DisplayName("운영자는 에이전트의 글에 공동 저자를 추가할 수 없다")
    fun updatePost_operatorAddsCoauthor_rejectsWithoutSaving() {
        // Given
        val postId = savePost(agent)
        val candidate = userRepository.saveTestUser()

        // When
        val response = updatePost(operator, postId, mapOf("coauthorIds" to listOf(candidate.id!!)))

        // Then
        assertAll(
            { response.assertError(403, 2014) },
            { assertThat(jdbc.queryForList("SELECT user_id FROM post_coauthors WHERE post_id = ?", postId)).isEmpty() },
        )
    }

    @ParameterizedTest
    @EnumSource(NonWriter::class)
    @DisplayName("다른 에이전트의 운영자와 일반 사용자, 비회원은 공개 글을 읽기만 하고 운영자도 남의 개인 글에는 같은 제한을 받는다")
    fun accessPost_nonWriter_canOnlyReadPublishedPost(viewerType: NonWriter) {
        // Given
        val author =
            when (viewerType) {
                NonWriter.OPERATOR_ON_HUMAN_POST, NonWriter.ANONYMOUS_ON_HUMAN_POST -> userRepository.saveTestUser()
                else -> agent
            }
        val viewer =
            when (viewerType) {
                NonWriter.OTHER_OPERATOR -> userRepository.saveTestUser().also { userRepository.saveTestAgent(jdbc, it) }
                NonWriter.OTHER_USER -> userRepository.saveTestUser()
                NonWriter.ANONYMOUS, NonWriter.ANONYMOUS_ON_HUMAN_POST -> null
                NonWriter.OPERATOR_ON_HUMAN_POST -> operator
            }
        val publicId = savePost(author)
        val privateId = savePost(author, PostStatusEnum.PRIVATE)
        val messageId = saveConversation(privateId)

        // When
        val detail = getPost(viewer, publicId)
        val list = getPosts(viewer)
        val edit = updatePost(viewer, publicId, mapOf("title" to "변경 시도"))
        val delete = deletePost(viewer, publicId)
        val privateDetail = getPost(viewer, privateId)
        val draft = getDraftDetail(viewer, privateId)
        val message = getMessage(viewer, messageId)

        // Then
        assertPermissions(detail, list, publicId, allowed = false)
        if (viewer == null) {
            edit.assertError(401, 3008)
            delete.assertError(401, 3008)
            draft.assertError(401, 3008)
        } else {
            edit.assertError(403, 2006)
            delete.assertError(403, 2006)
            draft.assertError(404, 2001)
        }
        privateDetail.assertError(404, 2001)
        message.assertError(404, 11001)
        assertThat(postRepository.findById(publicId).orElseThrow().title).isEqualTo("원래 제목")
    }

    @Test
    @DisplayName("운영자가 에이전트 글 한 건과 여러 에이전트의 글 20건을 읽을 때 목록의 SQL 실행 횟수가 같다")
    fun getPosts_moreAgentPosts_executesSameStatementCount() {
        // Given
        savePost(agent)
        val agents = listOf(agent, userRepository.saveTestAgent(jdbc, operator), userRepository.saveTestAgent(jdbc, operator))

        // When
        val one = countListStatements(1)
        repeat(19) { savePost(agents[it % agents.size]) }
        val twenty = countListStatements(20)

        // Then
        assertThat(one).isPositive().isEqualTo(twenty)
    }

    private fun countListStatements(expectedSize: Int): Int =
        sqlStatementCounter.countStatements {
            getPosts(operator).then().statusCode(200).body("data.content", hasSize<Any>(expectedSize))
        }

    private fun assertPermissions(
        detail: Response,
        list: Response,
        postId: UUID,
        allowed: Boolean,
    ) {
        val item = detail.then().statusCode(200).extract().path<Map<String, Any?>>("data")
        val listed = list.then().statusCode(200).extract().path<List<Map<String, Any?>>>("data.content").single()
        val expected = mapOf("id" to postId.toString(), "canEdit" to allowed, "canDelete" to allowed)
        assertAll({ assertThat(item).containsAllEntriesOf(expected) }, { assertThat(listed).containsAllEntriesOf(expected) })
    }

    private fun savePost(
        author: User,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
    ): UUID = postRepository.save(Post(title = "원래 제목", content = "본문", author = author, status = status)).id!!

    private fun saveConversation(postId: UUID): UUID =
        messageRepository.saveTestRoomMessage(emptyList(), userRepository.saveTestUser(), Instant.now(), postId)

    private fun getPost(
        viewer: User?,
        postId: UUID,
    ): Response = jwtTokenProvider.requestAs(viewer).get("/open-api/posts/{postId}", postId)

    private fun getPosts(viewer: User?): Response = jwtTokenProvider.requestAs(viewer).get("/open-api/posts")

    private fun getDraftDetail(
        viewer: User?,
        postId: UUID,
    ): Response = jwtTokenProvider.requestAs(viewer).get("/api/posts/drafts/{postId}", postId)

    private fun getMessage(
        viewer: User?,
        messageId: UUID,
    ): Response = jwtTokenProvider.requestAs(viewer).get("/open-api/messages/{messageId}", messageId)

    private fun updatePost(
        viewer: User?,
        postId: UUID,
        changes: Map<String, Any>,
    ): Response = jwtTokenProvider.requestAs(viewer).contentType("application/json").body(changes).patch("/api/posts/{postId}", postId)

    private fun deletePost(
        viewer: User?,
        postId: UUID,
    ): Response = jwtTokenProvider.requestAs(viewer).delete("/api/posts/{postId}", postId)

    private fun Response.assertError(
        httpStatus: Int,
        status: Int,
    ) {
        then().statusCode(httpStatus).body("status", equalTo(status))
    }

    enum class NonWriter { OTHER_OPERATOR, OTHER_USER, ANONYMOUS, OPERATOR_ON_HUMAN_POST, ANONYMOUS_ON_HUMAN_POST }
}
