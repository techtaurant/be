package com.techtaurant.mainserver.user.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.message.application.MessageLikeLogService
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.room.saveTestRoomMessage
import com.techtaurant.mainserver.security.enums.OAuthProvider
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserRole
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.ArgumentMatchers.anyList
import org.mockito.Mockito.doThrow
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

@DisplayName("회사 계정을 지울 때 메시지 추천 되돌리기 통합 테스트")
class CompanyMessageLikeCleanupIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageLikeLogService: MessageLikeLogService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    private val company by lazy { saveUser(UserRole.COMPANY) }
    private val author by lazy { userRepository.saveTestUser() }
    private val otherUser by lazy { userRepository.saveTestUser() }
    private lateinit var admin: User

    @BeforeEach
    fun setUpAdmin() {
        admin = saveUser(UserRole.ADMIN)
    }

    @Test
    @DisplayName("회사를 지우면 회사가 메시지와 답글에 누른 추천과 비추천만 점수에서 빠지고, 다른 사람의 몫과 이미 어긋나 있던 점수는 그대로다")
    fun deleteCompany_likedAndDislikedMessages_revertsOnlyCompanyLikes() {
        // Given
        val likedMessageId = insertMessageWithLikes(company to LikeStatus.LIKE, otherUser to LikeStatus.DISLIKE)
        val dislikedMessageId = insertMessageWithLikes(company to LikeStatus.DISLIKE, otherUser to LikeStatus.LIKE)
        val untouchedMessageId = insertMessageWithLikes(otherUser to LikeStatus.LIKE)
        val likedReplyId = insertMessageWithLikes(company to LikeStatus.LIKE, parentMessageId = untouchedMessageId)
        val dislikedDeletedMessageId = insertMessageWithLikes(company to LikeStatus.DISLIKE)
        insertMessageWithLikes(company to LikeStatus.LIKE, otherUser to LikeStatus.LIKE, author = company)
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", dislikedDeletedMessageId)
        jdbcTemplate.update("UPDATE messages SET like_count = like_count + 5")

        // When
        deleteCompany().statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(findLikeCounts()).isEqualTo(
            mapOf(
                likedMessageId to 5L - 1L,
                dislikedMessageId to 5L + 1L,
                untouchedMessageId to 5L + 1L,
                likedReplyId to 5L,
                dislikedDeletedMessageId to 5L,
            ),
        )
        assertThat(findLikeLogs()).containsExactlyInAnyOrder(
            Triple(likedMessageId, otherUser.id, false),
            Triple(dislikedMessageId, otherUser.id, true),
            Triple(untouchedMessageId, otherUser.id, true),
        )
    }

    @Test
    @DisplayName("회사가 누른 메시지가 많아져도 회사를 지울 때 보내는 SQL의 수는 같다")
    fun deleteCompany_moreLikedMessages_keepsStatementCount() {
        // Given
        val busyCompany = saveUser(UserRole.COMPANY)
        insertMessageWithLikes(company to LikeStatus.LIKE)
        insertMessageWithLikes(company to LikeStatus.DISLIKE)
        repeat(5) { insertMessageWithLikes(busyCompany to LikeStatus.LIKE) }
        repeat(5) { insertMessageWithLikes(busyCompany to LikeStatus.DISLIKE) }

        // When
        val statementCounts = listOf(company, busyCompany).map { sqlStatementCounter.countStatements { deleteCompany(it) } }

        // Then
        assertThat(statementCounts.distinct()).hasSize(1)
        assertThat(findLikeCounts().values.toList()).hasSize(12).containsOnly(0L)
    }

    @Test
    @DisplayName("회사를 지우다가 커밋 직전에 실패하면 추천 기록, 점수, 계정이 모두 지우기 전 그대로다")
    fun deleteCompany_failsBeforeCommit_keepsLikesAndAccount() {
        // Given
        insertMessageWithLikes(company to LikeStatus.LIKE, otherUser to LikeStatus.LIKE)
        insertMessageWithLikes(company to LikeStatus.DISLIKE)
        saveProfileImage(company)
        doThrow(IllegalStateException("S3 unavailable")).`when`(s3StorageService).deleteObjects(anyList())
        val likesBeforeDelete = findLikeCounts() to findLikeLogs()

        // When
        val response = deleteCompany()

        // Then
        response.statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
        assertThat(findLikeCounts() to findLikeLogs()).isEqualTo(likesBeforeDelete)
        assertThat(userRepository.existsById(company.id!!)).isTrue()
    }

    @Test
    @DisplayName("같은 회사를 동시에 두 번 지우면 점수를 한 번만 되돌리고, 뒤의 요청은 없는 회사를 지울 때처럼 404를 받는다")
    fun deleteCompany_twiceConcurrently_revertsOnceAndReturnsNotFound() {
        // Given
        val messageId = insertMessageWithLikes(company to LikeStatus.LIKE, otherUser to LikeStatus.LIKE)

        // When
        val (firstResponse, secondResponse) = requestWhileLocked(listOf(messageId), { deleteCompany() }, { deleteCompany() })

        // Then
        firstResponse.statusCode(HttpStatus.NO_CONTENT.value())
        assertStatus(secondResponse, UserStatus.COMPANY_NOT_FOUND)
        assertThat(findLikeCounts()).isEqualTo(mapOf(messageId to 1L))
    }

    @ParameterizedTest
    @CsvSource("NONE,LIKE", "LIKE,DISLIKE", "DISLIKE,LIKE", "LIKE,NONE")
    @DisplayName("회사가 누른 요청이 끝나기 전에 그 회사를 지워도 둘 다 성공하고, 마지막에 누른 것까지 되돌린다")
    fun deleteCompany_whileCompanyLikeInProgress_revertsLastLikeStatus(
        previousStatus: LikeStatus,
        nextStatus: LikeStatus,
    ) {
        // Given
        val messageId = insertMessageWithLikes(company to previousStatus, otherUser to LikeStatus.LIKE)

        // When
        val (likeResponse, deleteResponse) =
            requestWhileLocked(listOf(messageId), { recordLike(messageId, company, nextStatus) }, { deleteCompany() })

        // Then
        likeResponse.statusCode(HttpStatus.OK.value())
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(findLikeCounts()).isEqualTo(mapOf(messageId to 1L))
    }

    @ParameterizedTest
    @CsvSource("NONE,LIKE,false", "NONE,DISLIKE,true", "LIKE,DISLIKE,false", "DISLIKE,LIKE,false", "LIKE,NONE,false")
    @DisplayName("회사를 지우는 중에 그 회사가 처음 누르거나 바꾸거나 취소하면 없는 사용자처럼 404를 받고, 다른 사람의 표만 점수에 남는다")
    fun deleteCompany_companyLikesDuringDelete_rejectsLateLike(
        previousStatus: LikeStatus,
        nextStatus: LikeStatus,
        isOwnMessage: Boolean,
    ) {
        // Given
        // 메시지를 id 순서로 잠그는 삭제가 뒤의 메시지를 잠그기 전에 멈추도록 앞의 메시지를 잡아 둔다.
        val (lockedMessageId, messageId) =
            List(2) { insertMessageWithLikes(author = if (isOwnMessage) company else author) }.sortedBy { it.toString() }
        messageLikeLogService.recordLike(lockedMessageId, company.id!!, LikeStatus.LIKE)
        messageLikeLogService.recordLike(messageId, company.id!!, previousStatus)
        messageLikeLogService.recordLike(messageId, otherUser.id!!, LikeStatus.LIKE)

        // When
        val (deleteResponse, likeResponse) =
            requestWhileLocked(listOf(lockedMessageId), { deleteCompany() }, { recordLike(messageId, company, nextStatus) })

        // Then
        deleteResponse.statusCode(HttpStatus.NO_CONTENT.value())
        assertStatus(likeResponse, UserStatus.USER_NOT_FOUND)
        assertThat(findLikeCounts()).isEqualTo(if (isOwnMessage) emptyMap() else mapOf(lockedMessageId to 0L, messageId to 1L))
        assertThat(findLikeLogs().map { it.second }).isEqualTo(if (isOwnMessage) emptyList() else listOf(otherUser.id))
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    @DisplayName("회사가 추천한 메시지를 다른 사람이 누르는 중에 회사를 지워도 둘 다 성공하고 다른 사람의 추천만 남는다")
    fun deleteCompany_whileOtherUserLikes_keepsOtherUserLike(isDeletedFirst: Boolean) {
        // Given
        val messageId = insertMessageWithLikes(company to LikeStatus.LIKE)
        val requests =
            listOf({ recordLike(messageId, otherUser, LikeStatus.LIKE) }, { deleteCompany() })
                .let { if (isDeletedFirst) it.reversed() else it }

        // When
        val responses = requestWhileLocked(listOf(messageId), *requests.toTypedArray())

        // Then
        assertThat(responses.map { it.extract().statusCode() })
            .containsExactlyInAnyOrder(HttpStatus.OK.value(), HttpStatus.NO_CONTENT.value())
        assertThat(findLikeCounts()).isEqualTo(mapOf(messageId to 1L))
        assertThat(findLikeLogs()).containsExactly(Triple(messageId, otherUser.id, true))
    }

    @Test
    @DisplayName("같은 메시지들을 서로 다른 순서로 누른 두 회사를 동시에 지워도 둘 다 성공한다")
    fun deleteCompany_twoCompaniesLikedSameMessages_deletesBoth() {
        // Given
        val otherCompany = saveUser(UserRole.COMPANY)
        val (firstMessageId, lastMessageId) = List(2) { insertMessageWithLikes() }
        val lockedMessageIds = List(2) { insertMessageWithLikes() }
        listOf(firstMessageId, lockedMessageIds[0], lastMessageId)
            .forEach { messageLikeLogService.recordLike(it, company.id!!, LikeStatus.LIKE) }
        listOf(lastMessageId, lockedMessageIds[1], firstMessageId)
            .forEach { messageLikeLogService.recordLike(it, otherCompany.id!!, LikeStatus.LIKE) }

        // When
        val responses = requestWhileLocked(lockedMessageIds, { deleteCompany() }, { deleteCompany(otherCompany) })

        // Then
        assertThat(responses.map { it.extract().statusCode() }).containsOnly(HttpStatus.NO_CONTENT.value())
        assertThat(findLikeCounts().values.toList()).containsOnly(0L)
    }

    @ParameterizedTest
    @EnumSource(MessageKind::class, names = ["MESSAGE", "REPLY", "POST"])
    @DisplayName("서로 상대가 쓴 메시지, 상대의 답글 아래에 달린 답글, 상대가 쓴 글을 추천한 두 회사를 동시에 지워도 둘 다 성공한다")
    fun deleteCompany_twoCompaniesLikedEachOther_deletesBoth(kind: MessageKind) {
        // Given
        val otherCompany = saveUser(UserRole.COMPANY)
        listOf(company to otherCompany, otherCompany to company).forEach { (writer, liker) ->
            messageLikeLogService.recordLike(insertMessageDeletedWith(writer, kind), liker.id!!, LikeStatus.LIKE)
        }
        // 삭제가 메시지를 잠근 뒤 추천 기록을 지우려다 멈추도록 기록을 잡아 둔다.
        val likeLogIds = jdbcTemplate.queryForList("SELECT id FROM message_like_log", UUID::class.java)

        // When
        val responses =
            requestWhileLocked(likeLogIds, { deleteCompany() }, { deleteCompany(otherCompany) }, table = "message_like_log")

        // Then
        assertThat(responses.map { it.extract().statusCode() }).containsOnly(HttpStatus.NO_CONTENT.value())
        assertThat(findLikeLogs()).isEmpty()
        assertThat(findLikeCounts().values.toList()).allMatch { it == 0L }
    }

    @Test
    @DisplayName("추천이 메시지를 기다리는 동안에도 같은 사용자가 다른 메시지에 누른 추천은 기다리지 않고 끝난다")
    fun recordLike_whileWaitingForMessage_doesNotBlockSameUser() {
        // Given
        val lockedMessageId = insertMessageWithLikes()
        val otherMessageId = insertMessageWithLikes()
        val finishedMessageIds = CopyOnWriteArrayList<UUID>()
        val requests =
            listOf(lockedMessageId, otherMessageId).map { messageId ->
                { recordLike(messageId, otherUser, LikeStatus.LIKE).also { finishedMessageIds += messageId } }
            }

        // When
        val responses = requestWhileLocked(listOf(lockedMessageId), *requests.toTypedArray())

        // Then
        assertThat(responses.map { it.extract().statusCode() }).containsOnly(HttpStatus.OK.value())
        assertThat(finishedMessageIds).containsExactly(otherMessageId, lockedMessageId)
    }

    private fun saveUser(role: UserRole): User =
        userRepository.save(
            User(
                name = "계정-${UUID.randomUUID()}",
                email = "account-${UUID.randomUUID()}@example.com",
                provider = OAuthProvider.SYSTEM,
                identifier = "account-${UUID.randomUUID()}",
                role = role,
                profileImageUrl = "https://example.com/profile.png",
            ),
        )

    private fun saveProfileImage(user: User) {
        attachmentRepository.save(
            Attachment(
                referenceId = user.id!!,
                referenceType = AttachmentReferenceType.USER,
                objectKey = "users/${user.id}/profile.png",
                status = AttachmentStatus.CONFIRMED,
                originalFileName = "profile.png",
                contentType = "image/png",
                fileSize = 1024,
            ),
        )
    }

    private fun insertMessageWithLikes(
        vararg likes: Pair<User, LikeStatus>,
        author: User = this.author,
        parentMessageId: UUID? = null,
    ): UUID {
        val messageId = jdbcTemplate.insertTestMessage(author, parentMessageId = parentMessageId)
        likes.forEach { (user, likeStatus) -> messageLikeLogService.recordLike(messageId, user.id!!, likeStatus) }
        return messageId
    }

    private fun insertMessageDeletedWith(
        writer: User,
        kind: MessageKind,
    ): UUID =
        when (kind) {
            MessageKind.POST -> {
                val post = postRepository.save(Post(title = "글", content = "본문", author = writer))
                messageRepository.saveTestRoomMessage(emptyList(), writer, "본문", post.createdAt, kind, post.id)
            }
            MessageKind.REPLY -> {
                val rootMessageId = insertMessageWithLikes()
                val replyId = insertMessageWithLikes(author = writer, parentMessageId = rootMessageId)
                jdbcTemplate.insertTestMessage(author, parentMessageId = replyId, rootMessageId = rootMessageId)
            }
            else -> insertMessageWithLikes(author = writer)
        }

    private fun recordLike(
        messageId: UUID,
        user: User,
        likeStatus: LikeStatus,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(user).contentType(ContentType.JSON).body(mapOf("likeStatus" to likeStatus))
            .post("/api/messages/{messageId}/like", messageId).then()

    private fun deleteCompany(company: User = this.company): ValidatableResponse =
        jwtTokenProvider.requestAs(admin).delete("/admin/companies/{companyUserId}", company.id).then()

    // 요청을 하나씩 보내 잠금을 기다리거나 끝난 것을 보고 다음 요청을 보낸다. 모두 보낸 뒤에 커밋해 요청끼리 반드시 겹치게 한다.
    private fun requestWhileLocked(
        rowIds: List<UUID>,
        vararg requests: () -> ValidatableResponse,
        table: String = "messages",
    ): List<ValidatableResponse> {
        val sentRequests = mutableListOf<CompletableFuture<ValidatableResponse>>()
        TransactionTemplate(transactionManager).executeWithoutResult {
            rowIds.forEach { jdbcTemplate.queryForList("SELECT id FROM $table WHERE id = ? FOR UPDATE", it) }
            requests.forEach { request ->
                sentRequests += CompletableFuture.supplyAsync(request)
                await().pollInSameThread().atMost(30, TimeUnit.SECONDS).until {
                    val waitingCount =
                        jdbcTemplate.queryForObject("SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted", Int::class.java)!!
                    waitingCount + sentRequests.count { it.isDone } >= sentRequests.size
                }
            }
        }
        return sentRequests.map { it.get(30, TimeUnit.SECONDS) }
    }

    private fun findLikeCounts(): Map<UUID, Long> =
        jdbcTemplate.query("SELECT id, like_count FROM messages") { row, _ ->
            row.getObject("id", UUID::class.java) to row.getLong("like_count")
        }.toMap()

    private fun findLikeLogs(): List<Triple<UUID, UUID?, Boolean>> =
        jdbcTemplate.query("SELECT message_id, user_id, is_liked FROM message_like_log ORDER BY id") { row, _ ->
            Triple(
                row.getObject("message_id", UUID::class.java),
                row.getObject("user_id", UUID::class.java),
                row.getBoolean("is_liked"),
            )
        }

    private fun assertStatus(
        response: ValidatableResponse,
        status: UserStatus,
    ) {
        response.statusCode(status.getHttpStatusCode()).body("status", equalTo(status.getCustomStatusCode()))
    }
}
