package com.techtaurant.mainserver.user.application

import com.techtaurant.mainserver.agent.saveTestAgent
import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.user.dto.UserSummaryResponse
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

@DisplayName("사람 요약 통합 테스트")
class UserSummaryIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userSummaryReadService: UserSummaryReadService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var jdbc: JdbcTemplate

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @BeforeEach
    fun stubS3() {
        doReturn(UPLOADED_IMAGE_URL).`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("사람과 에이전트를 함께 조회하면 에이전트의 요약에만 isAgent가 true다")
    fun getUserSummaries_humanAndAgent_returnsAgentFlagByRole() {
        // Given
        val human = userRepository.saveTestUser()
        val agent = userRepository.saveTestAgent(jdbc, human)

        // When
        val summaries = userSummaryReadService.getUserSummaries(listOf(human.id!!, agent.id!!))

        // Then
        assertThat(summaries).containsEntry(human.id!!, summaryOf(human, human.profileImageUrl, isAgent = false))
            .containsEntry(agent.id!!, summaryOf(agent, null, isAgent = true))
    }

    @Test
    @DisplayName("올린 이미지, 로그인 제공자의 이미지 순서로 주소를 주고 둘 다 없는 사람은 null을 준다")
    fun getUserSummaries_differentImageSources_returnsUploadedThenProviderThenNull() {
        // Given
        val uploadedImageUser = saveUserWithUploadedImage()
        val providerImageUser = userRepository.saveTestUser()
        val noImageUser = userRepository.save(userRepository.saveTestUser().apply { profileImageUrl = "" })

        // When
        val summaries = userSummaryReadService.getUserSummaries(listOf(uploadedImageUser, providerImageUser, noImageUser).map { it.id!! })

        // Then
        assertThat(summaries.values).containsExactlyInAnyOrder(
            summaryOf(uploadedImageUser, UPLOADED_IMAGE_URL),
            summaryOf(providerImageUser, providerImageUser.profileImageUrl),
            summaryOf(noImageUser, null),
        )
    }

    @Test
    @DisplayName("올린 이미지가 있다고 적혀 있지만 확정된 첨부를 찾지 못하면 로그인 제공자의 주소를 준다")
    fun getUserSummaries_confirmedAttachmentMissing_returnsProviderImageUrl() {
        // Given
        val user = saveUserWithUploadedImage(attachmentStatus = AttachmentStatus.TMP)

        // When
        val summaries = userSummaryReadService.getUserSummaries(listOf(user.id!!))

        // Then
        assertThat(summaries.values).containsExactly(summaryOf(user, user.profileImageUrl))
    }

    @Test
    @DisplayName("사람 1명을 읽을 때와 20명을 읽을 때 모두 SQL을 두 번 실행한다")
    fun getUserSummaries_moreUsers_executesSameStatementCount() {
        // Given
        val userIds = List(20) { saveUserWithUploadedImage().id!! }

        // When
        val singleUserStatementCount = sqlStatementCounter.countStatements { userSummaryReadService.getUserSummaries(userIds.take(1)) }
        val manyUsersStatementCount = sqlStatementCounter.countStatements { userSummaryReadService.getUserSummaries(userIds) }

        // Then
        assertThat(listOf(singleUserStatementCount, manyUsersStatementCount)).containsExactly(2, 2)
    }

    @Test
    @DisplayName("같은 id를 여러 번 넘겨도 결과는 1건이고 SQL 수는 id 하나를 넘길 때와 같다")
    fun getUserSummaries_duplicatedIds_readsUserOnce() {
        // Given
        val userId = saveUserWithUploadedImage().id!!
        val singleIdStatementCount = sqlStatementCounter.countStatements { userSummaryReadService.getUserSummaries(listOf(userId)) }
        var summaries: Map<UUID, UserSummaryResponse>? = null

        // When
        val duplicatedIdsStatementCount =
            sqlStatementCounter.countStatements { summaries = userSummaryReadService.getUserSummaries(listOf(userId, userId, userId)) }

        // Then
        assertThat(summaries).containsOnlyKeys(userId)
        assertThat(duplicatedIdsStatementCount).isEqualTo(singleIdStatementCount)
    }

    @Test
    @DisplayName("없는 id를 섞어 읽으면 그 id만 빠지고 나머지 사람은 온다")
    fun getUserSummaries_unknownIdIncluded_omitsOnlyUnknownId() {
        // Given
        val firstUserId = userRepository.saveTestUser().id!!
        val secondUserId = userRepository.saveTestUser().id!!

        // When
        val summaries = userSummaryReadService.getUserSummaries(listOf(firstUserId, UUID.randomUUID(), secondUserId))

        // Then
        assertThat(summaries).containsOnlyKeys(firstUserId, secondUserId)
    }

    @Test
    @DisplayName("빈 목록을 넘기면 빈 결과를 주고, 사람을 읽을 때와 달리 SQL을 실행하지 않는다")
    fun getUserSummaries_emptyIds_returnsEmptyWithoutStatement() {
        // Given
        val userId = userRepository.saveTestUser().id!!
        val userStatementCount = sqlStatementCounter.countStatements { userSummaryReadService.getUserSummaries(listOf(userId)) }
        var summaries: Map<UUID, UserSummaryResponse>? = null

        // When
        val emptyStatementCount = sqlStatementCounter.countStatements { summaries = userSummaryReadService.getUserSummaries(emptyList()) }

        // Then
        assertThat(userStatementCount).isPositive()
        assertThat(emptyStatementCount).isZero()
        assertThat(summaries).isEmpty()
    }

    private fun saveUserWithUploadedImage(attachmentStatus: AttachmentStatus = AttachmentStatus.CONFIRMED): User {
        val user = userRepository.saveTestUser()
        val attachment =
            attachmentRepository.save(
                Attachment(
                    referenceId = user.id,
                    referenceType = AttachmentReferenceType.USER,
                    objectKey = "users/${user.id}/profile.png",
                    status = attachmentStatus,
                    originalFileName = "profile.png",
                    contentType = "image/png",
                    fileSize = 1024L,
                ),
            )
        return userRepository.save(user.apply { serviceProfileImageAttachmentId = attachment.id })
    }

    private fun summaryOf(
        user: User,
        profileImageUrl: String?,
        isAgent: Boolean = false,
    ): UserSummaryResponse =
        UserSummaryResponse(id = user.id!!, name = user.name, handle = user.handle!!, profileImageUrl = profileImageUrl, isAgent = isAgent)

    companion object {
        private const val UPLOADED_IMAGE_URL = "https://cdn.example.com/users/uploaded-profile.png"
    }
}
