package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.message.requestWhileLocked
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("회사 계정을 지울 때 메시지 리포스트 되돌리기 통합 테스트")
class CompanyMessageRepostCleanupIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val company by lazy { saveUser(UserRole.COMPANY) }
    private val admin by lazy { saveUser(UserRole.ADMIN) }
    private val otherUser by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("회사를 지우면 회사가 한 리포스트만 수에서 빠지고 다른 사람의 리포스트는 그대로다")
    fun deleteCompany_repostedMessages_revertsOnlyCompanyReposts() {
        // Given
        val messageIdRepostedByBoth = insertMessageWithReposts(company, otherUser)
        val messageIdRepostedByCompany = insertMessageWithReposts(company)
        val messageIdRepostedByOther = insertMessageWithReposts(otherUser)

        // When
        deleteCompany().statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(findRepostCountsAndUserIds()).isEqualTo(
            mapOf(
                messageIdRepostedByBoth to (1 to listOf(otherUser.id)),
                messageIdRepostedByCompany to (0 to emptyList()),
                messageIdRepostedByOther to (1 to listOf(otherUser.id)),
            ),
        )
    }

    @Test
    @DisplayName("회사의 리포스트가 끝나기 전에 그 회사를 지워도 둘 다 성공하고, 마지막 리포스트까지 되돌린다")
    fun deleteCompany_whileCompanyRepostInProgress_revertsLastRepost() {
        // Given
        val repostedMessageId = insertMessageWithReposts(company)
        val messageId = insertMessageWithReposts(otherUser)

        // When
        val (repostResponse, deleteResponse) =
            jdbcTemplate.requestWhileLocked(LOCK_MESSAGES, { repostAsCompany(messageId) }, { deleteCompany() })

        // Then
        repostResponse.statusCode(HttpStatus.CREATED.value())
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(findRepostCountsAndUserIds())
            .isEqualTo(mapOf(repostedMessageId to (0 to emptyList()), messageId to (1 to listOf(otherUser.id))))
    }

    @Test
    @DisplayName("회사를 지우는 중에 그 회사가 리포스트하면 없는 사용자처럼 404를 받고, 다른 사람의 리포스트만 남는다")
    fun deleteCompany_companyRepostsDuringDelete_rejectsLateRepost() {
        // Given
        val repostedMessageId = insertMessageWithReposts(company)
        val messageId = insertMessageWithReposts(otherUser)

        // When
        val (deleteResponse, repostResponse) =
            jdbcTemplate.requestWhileLocked(LOCK_MESSAGES, { deleteCompany() }, { repostAsCompany(messageId) })

        // Then
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        repostResponse.statusCode(HttpStatus.NOT_FOUND.value()).body("status", equalTo(UserStatus.USER_NOT_FOUND.getCustomStatusCode()))
        assertThat(findRepostCountsAndUserIds())
            .isEqualTo(mapOf(repostedMessageId to (0 to emptyList()), messageId to (1 to listOf(otherUser.id))))
    }

    private fun saveUser(role: UserRole): User = userRepository.save(userRepository.saveTestUser().also { it.role = role })

    private fun insertMessageWithReposts(vararg users: User): UUID {
        val messageId = jdbcTemplate.insertTestMessage(otherUser)
        users.forEach {
            jdbcTemplate.update("INSERT INTO message_reposts (message_id, user_id, created_at_utc) VALUES (?, ?, now())", messageId, it.id)
        }
        jdbcTemplate.update("UPDATE messages SET repost_count = ? WHERE id = ?", users.size, messageId)
        return messageId
    }

    private fun repostAsCompany(messageId: UUID): ValidatableResponse =
        jwtTokenProvider.requestAs(company).post("/api/messages/{messageId}/repost", messageId).then()

    private fun deleteCompany(): ValidatableResponse =
        jwtTokenProvider.requestAs(admin).delete("/admin/companies/{companyUserId}", company.id).then()

    private fun findRepostCountsAndUserIds(): Map<UUID, Pair<Int, List<UUID>>> {
        val userIdsByMessageId =
            jdbcTemplate.queryForList("SELECT message_id, user_id FROM message_reposts")
                .groupBy({ it["message_id"] }, { it["user_id"] as UUID })
        return jdbcTemplate.queryForList("SELECT id, repost_count FROM messages").associate {
            it["id"] as UUID to ((it["repost_count"] as Long).toInt() to userIdsByMessageId[it["id"]].orEmpty())
        }
    }

    companion object {
        private const val LOCK_MESSAGES = "SELECT id FROM messages FOR UPDATE"
    }
}
