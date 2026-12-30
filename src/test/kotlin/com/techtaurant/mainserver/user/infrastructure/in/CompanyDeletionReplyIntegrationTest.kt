package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.StatusIfs
import com.techtaurant.mainserver.message.enums.MessageStatus
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.message.requestWhileLocked
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("회사 계정 삭제와 답글 작성이 겹칠 때의 통합 테스트")
class CompanyDeletionReplyIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val company by lazy { userRepository.save(userRepository.saveTestUser(handle = "company").also { it.role = UserRole.COMPANY }) }
    private val admin by lazy { userRepository.save(userRepository.saveTestUser().also { it.role = UserRole.ADMIN }) }
    private val author by lazy { userRepository.saveTestUser() }
    private val replier by lazy { userRepository.saveTestUser(handle = "replier") }

    @ParameterizedTest(name = "맨 위 메시지를 회사가 씀: {0}")
    @ValueSource(booleans = [true, false])
    @DisplayName("회사를 지우는 중에 회사의 답글에 답글을 달면 회사는 지워지고, 답글은 지워진 메시지에 단 것처럼 거부된다")
    fun createReply_duringCompanyDelete_returnsGoneOrNotFound(isCompanyRoot: Boolean) {
        // Given
        val rootMessageId = jdbcTemplate.insertTestMessage(if (isCompanyRoot) company else author)
        val companyReplyId = jdbcTemplate.insertTestMessage(company, parentMessageId = rootMessageId)
        val lockedMessageId = insertCompanyReplyInOtherConversation()
        // 메시지를 미리 잠그지 않는 삭제는 최신순이나 저장된 순서로 잠근다. 두 순서를 같게 해 잠근 메시지에서 멈추기 전에 회사의 답글을 잠그게 한다.
        listOf(companyReplyId, lockedMessageId, rootMessageId).forEachIndexed { index, messageId ->
            jdbcTemplate.update("UPDATE messages SET created_at_utc = now() - make_interval(hours => ?) WHERE id = ?", index, messageId)
        }

        // When
        val (deleteResponse, replyResponse) =
            jdbcTemplate.requestWhileLocked(lockingSql(lockedMessageId), { deleteCompany() }, { createReply(companyReplyId) })

        // Then
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        assertRejected(replyResponse, if (isCompanyRoot) MessageStatus.MESSAGE_ALREADY_DELETED else MessageStatus.MESSAGE_NOT_FOUND)
        assertThat(findAuthorIds()).doesNotContain(company.id, replier.id)
    }

    @ParameterizedTest(name = "맨 위 메시지를 회사가 씀: {0}")
    @ValueSource(booleans = [true, false])
    @DisplayName("회사의 답글이 끝나기 전에 그 회사를 지워도 둘 다 성공하고, 그 답글까지 지워진다")
    fun deleteCompany_whileCompanyReplyInProgress_deletesLastReply(isCompanyRoot: Boolean) {
        // Given
        val parentMessageId = insertParentOfNextReply(isCompanyRoot)

        // When
        val (replyResponse, deleteResponse) =
            jdbcTemplate.requestWhileLocked(lockingSql(parentMessageId), { createReply(parentMessageId, company) }, { deleteCompany() })

        // Then
        replyResponse.statusCode(HttpStatus.CREATED.value())
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(findAuthorIds()).doesNotContain(company.id)
    }

    @ParameterizedTest(name = "맨 위 메시지를 회사가 씀: {0}")
    @ValueSource(booleans = [true, false])
    @DisplayName("회사를 언급한 답글이 끝나기 전에 그 회사를 지워도 둘 다 성공하고, 그 언급까지 지워진다")
    fun deleteCompany_whileMentioningReplyInProgress_deletesMention(isCompanyRoot: Boolean) {
        // Given
        val parentMessageId = insertParentOfNextReply(isCompanyRoot)

        // When
        val (replyResponse, deleteResponse) =
            jdbcTemplate.requestWhileLocked(
                lockingSql(parentMessageId),
                { createReply(parentMessageId, content = "@company 확인해 주세요") },
                { deleteCompany() },
            )

        // Then
        replyResponse.statusCode(HttpStatus.CREATED.value()).body("data.mentions.handle", equalTo(listOf("company")))
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(findMentionedUserIds()).isEmpty()
        assertThat(findAuthorIds().contains(replier.id)).isEqualTo(!isCompanyRoot)
    }

    @Test
    @DisplayName("회사를 지우는 중에 그 회사가 답글을 달면 없는 사용자처럼 404를 받고 답글이 달리지 않는다")
    fun createReply_companyRepliesDuringDelete_returnsNotFound() {
        // Given
        val rootMessageId = jdbcTemplate.insertTestMessage(author)
        val lockedMessageId = insertCompanyReplyInOtherConversation()

        // When
        val (deleteResponse, replyResponse) =
            jdbcTemplate.requestWhileLocked(lockingSql(lockedMessageId), { deleteCompany() }, { createReply(rootMessageId, company) })

        // Then
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        assertRejected(replyResponse, UserStatus.USER_NOT_FOUND)
        assertThat(findAuthorIds()).containsOnly(author.id)
    }

    @Test
    @DisplayName("회사를 지우는 중에 그 회사와 다른 사람을 함께 언급하면 답글은 달리고 다른 사람만 언급된다")
    fun createReply_mentionsCompanyDuringDelete_savesOnlyRemainingMention() {
        // Given
        val rootMessageId = jdbcTemplate.insertTestMessage(author)
        val lockedMessageId = insertCompanyReplyInOtherConversation()

        // When
        val (deleteResponse, replyResponse) =
            jdbcTemplate.requestWhileLocked(
                lockingSql(lockedMessageId),
                { deleteCompany() },
                { createReply(rootMessageId, content = "@company @replier 확인해 주세요") },
            )

        // Then
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        replyResponse.statusCode(HttpStatus.CREATED.value())
            .body("data.content", equalTo("@company @replier 확인해 주세요"))
            .body("data.mentions.handle", equalTo(listOf("replier")))
        assertThat(findMentionedUserIds()).containsExactly(replier.id)
    }

    // 회사 삭제가 이 답글에서 기다리게 하면 그 대화의 맨 위 메시지는 다른 사람의 것이라 시험하는 대화에 영향을 주지 않는다.
    private fun insertCompanyReplyInOtherConversation(): UUID =
        jdbcTemplate.insertTestMessage(company, parentMessageId = jdbcTemplate.insertTestMessage(author))

    // 회사의 메시지가 있는 대화에서 다른 사람이 쓴 답글이다. 이 답글을 잠그면 여기에 답글을 다는 요청이 맨 위 메시지를 잠근 채 기다린다.
    private fun insertParentOfNextReply(isCompanyRoot: Boolean): UUID {
        val rootMessageId = jdbcTemplate.insertTestMessage(if (isCompanyRoot) company else author)
        jdbcTemplate.insertTestMessage(company, parentMessageId = rootMessageId)
        return jdbcTemplate.insertTestMessage(author, parentMessageId = rootMessageId)
    }

    private fun lockingSql(messageId: UUID): String = "SELECT id FROM messages WHERE id = '$messageId' FOR UPDATE"

    private fun createReply(
        parentMessageId: UUID,
        writer: User = replier,
        content: String = "답글",
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(writer).contentType(ContentType.JSON).body(mapOf("content" to content))
            .post("/api/messages/{messageId}/replies", parentMessageId).then()

    private fun deleteCompany(): ValidatableResponse =
        jwtTokenProvider.requestAs(admin).delete("/admin/companies/{companyUserId}", company.id).then()

    private fun findAuthorIds(): List<UUID> = jdbcTemplate.queryForList("SELECT author_id FROM messages", UUID::class.java)

    private fun findMentionedUserIds(): List<UUID> =
        jdbcTemplate.queryForList("SELECT mentioned_user_id FROM message_mentions", UUID::class.java)

    private fun assertRejected(
        response: ValidatableResponse,
        status: StatusIfs,
    ) {
        response.statusCode(status.getHttpStatusCode()).body("status", equalTo(status.getCustomStatusCode()))
    }
}
