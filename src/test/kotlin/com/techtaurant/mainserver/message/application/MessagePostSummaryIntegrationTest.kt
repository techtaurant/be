package com.techtaurant.mainserver.message.application

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.entity.Attachment
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.message.dto.MessagePostSummaryResponse
import com.techtaurant.mainserver.message.dto.MessageResponse
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.message.insertTestMessage
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.organization.userSummaryBodyOf
import com.techtaurant.mainserver.post.dto.PostOrganizationResponse
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doAnswer
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

@DisplayName("메시지 응답의 글 요약 통합 테스트")
class MessagePostSummaryIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messagePostSummaryReadService: MessagePostSummaryReadService

    @Autowired
    private lateinit var messageResponseAssembler: MessageResponseAssembler

    @Autowired
    private lateinit var userSummaryReadService: UserSummaryReadService

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    private val author by lazy { userRepository.saveTestUser() }

    @BeforeEach
    fun stubS3() {
        doAnswer { urlOf(it.getArgument(0)) }.`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("조직 글의 대표 메시지와 줄 댓글에는 글의 지금 제목, 부제, 앞 300자, 조직, 공동 저자, 카테고리, 대표 이미지, 읽는 시간이 온다")
    fun getMessage_organizationPost_returnsPostSummary() {
        // Given
        val coauthors = List(2) { userRepository.saveTestUser() }.reversed()
        val content = "## 체크포인트\n".padEnd(501, '가')
        val post = saveOrganizationPost(content, coauthors)
        val messageIds = listOf(MessageKind.POST, MessageKind.LINE).map { saveMessage(it, post).id!! }
        postRepository.save(post.apply { title = "고친 제목" })

        // When
        val postSummaries = messageIds.map { getPostSummary(it) }

        // Then
        val expectedSummary =
            mapOf(
                "id" to post.id.toString(),
                "title" to "고친 제목",
                "subtitle" to "부제",
                "contentPreview" to content.take(300),
                "thumbnailUrl" to thumbnailUrlOf(post),
                "organization" to with(organizationOf(post)) { mapOf("id" to id.toString(), "name" to name, "logoUrl" to logoUrl) },
                "coauthors" to coauthors.map { userSummaryBodyOf(it) },
                "categoryPath" to "database/postgresql",
                "readingMinutes" to 2,
            )
        assertThat(postSummaries).containsExactly(expectedSummary, expectedSummary)
    }

    @Test
    @DisplayName("비공개 개인 글에 없는 값은 null이고 공동 저자는 빈 배열이며, 답글과 보통 메시지의 글 요약은 null이다")
    fun getMessage_personalPostOrMessageWithoutPost_returnsNullForMissingValues() {
        // Given
        val post = postRepository.save(Post(title = "글", content = "본문", author = author, status = PostStatusEnum.PRIVATE))
        val messageId = saveMessage(MessageKind.POST, post).id!!
        val messageIdsWithoutPost =
            listOf(jdbcTemplate.insertTestMessage(author, parentMessageId = messageId), jdbcTemplate.insertTestMessage(author))

        // When
        val postSummary = getPostSummary(messageId)
        val missingPostSummaries = messageIdsWithoutPost.map { getPostSummary(it) }

        // Then
        assertThat(postSummary).isEqualTo(
            mapOf(
                "id" to post.id.toString(),
                "title" to "글",
                "subtitle" to null,
                "contentPreview" to "본문",
                "thumbnailUrl" to null,
                "organization" to null,
                "coauthors" to emptyList<Any>(),
                "categoryPath" to null,
                "readingMinutes" to 1,
            ),
        )
        assertThat(missingPostSummaries).containsOnlyNulls()
    }

    @Test
    @DisplayName("대표 이미지는 지정한 이미지, 본문에 먼저 나온 확정된 이미지, null의 순서로 정하고, 없는 글은 결과에서 빠진다")
    fun getPostSummaries_differentImages_choosesDesignatedThenFirstInContent() {
        // Given
        val posts = List(4) { postRepository.save(Post(title = "글", content = "본문", author = author)) }
        val (designated, onlyInContent, designatedUnconfirmed, unconfirmed) = posts
        val images = posts.associateWith { post -> List(2) { saveImage(post.id!!) } }
        val unconfirmedImageIds = posts.takeLast(2).map { saveImage(it.id!!, status = AttachmentStatus.TMP).id }
        val lastSavedFirst = { post: Post -> images.getValue(post).reversed().joinToString { "![](${it.id})" } }

        designated.apply { content = lastSavedFirst(this) }.thumbnailImage = images.getValue(designated).first().id
        onlyInContent.content = "가".repeat(400) + "![](${UUID.randomUUID()})" + lastSavedFirst(onlyInContent)
        designatedUnconfirmed.apply { content = lastSavedFirst(this) }.thumbnailImage = unconfirmedImageIds.first()
        unconfirmed.content = "![](${unconfirmedImageIds.last()})"
        posts.forEach { postRepository.save(it) }

        // When
        val summaryByPostId = messagePostSummaryReadService.getPostSummaries(posts.map { it.id!! } + UUID.randomUUID())

        // Then
        assertThat(summaryByPostId.mapValues { it.value.thumbnailUrl }).isEqualTo(
            mapOf(
                designated.id to urlOf(images.getValue(designated).first().objectKey),
                onlyInContent.id to urlOf(images.getValue(onlyInContent).last().objectKey),
                designatedUnconfirmed.id to urlOf(images.getValue(designatedUnconfirmed).last().objectKey),
                unconfirmed.id to null,
            ),
        )
    }

    @Test
    @DisplayName("조직, 공동 저자, 이미지가 서로 다른 글 20개의 메시지를 조립해도 1개일 때와 SQL 수가 같고, 메시지마다 자기 글의 요약이 온다")
    fun assemble_moreMessagesOfPosts_executesSameStatementCount() {
        // Given
        val coauthors = List(20) { userRepository.saveTestUser() }
        val posts = coauthors.map { saveOrganizationPost(content = "본문", coauthors = listOf(it)) }
        val messages = posts.map { saveMessage(MessageKind.LINE, it) }
        var responses = emptyList<MessageResponse>()

        // When
        val singleMessageStatementCount =
            sqlStatementCounter.countStatements { messageResponseAssembler.assemble(messages.take(1), viewerId = null) }
        val manyMessagesStatementCount =
            sqlStatementCounter.countStatements { responses = messageResponseAssembler.assemble(messages, viewerId = null) }

        // Then
        val userById = userSummaryReadService.getUserSummaries(coauthors.map { it.id!! })
        assertThat(responses.map { it.post }).containsExactlyElementsOf(
            posts.zip(coauthors) { post, coauthor ->
                MessagePostSummaryResponse(
                    id = post.id!!,
                    title = post.title,
                    subtitle = post.subtitle,
                    contentPreview = post.content,
                    thumbnailUrl = thumbnailUrlOf(post),
                    organization = organizationOf(post),
                    coauthors = listOf(userById.getValue(coauthor.id!!)),
                    categoryPath = post.category?.path,
                    readingMinutes = 1,
                )
            },
        )
        assertThat(manyMessagesStatementCount).isEqualTo(singleMessageStatementCount)
    }

    private fun saveOrganizationPost(
        content: String,
        coauthors: List<User>,
    ): Post {
        val organization = organizationRepository.saveTestOrganization(name = "조직-${UUID.randomUUID()}".take(20))
        val organizationId = organization.id!!
        organization.logoAttachmentId = saveImage(organizationId, AttachmentReferenceType.ORGANIZATION).id
        organizationRepository.save(organization)
        val category = Category(user = null, name = "postgresql", path = "database/postgresql", depth = 2, organizationId = organizationId)
        val post =
            Post(
                title = "글-${UUID.randomUUID()}",
                content = content,
                author = author,
                category = categoryRepository.save(category),
                organizationId = organizationId,
                subtitle = "부제",
            )
        postRepository.save(post).thumbnailImage = saveImage(post.id!!).id
        coauthors.forEach { postCoauthorRepository.saveCoauthors(post.id!!, listOf(it.id!!)) }
        return postRepository.save(post)
    }

    private fun saveImage(
        referenceId: UUID,
        referenceType: AttachmentReferenceType = AttachmentReferenceType.POST,
        status: AttachmentStatus = AttachmentStatus.CONFIRMED,
    ): Attachment = attachmentRepository.saveTestAttachment(referenceId, referenceType, "files/${UUID.randomUUID()}.png", status)

    private fun saveMessage(
        kind: MessageKind,
        post: Post,
    ): Message {
        val message = Message(kind = kind, authorId = author.id!!, content = "본문", postId = post.id)
        return messageRepository.saveRootMessage(message, tagIds = emptyList())
    }

    private fun getPostSummary(messageId: UUID): Map<String, Any?>? =
        jwtTokenProvider.requestAs(author).get("/open-api/messages/{messageId}", messageId).then()
            .statusCode(HttpStatus.OK.value())
            .extract()
            .path<Map<String, Map<String, Any?>?>>("data")
            .also { assertThat(it).containsKey("post") }["post"]

    private fun thumbnailUrlOf(post: Post): String = imageUrlOf(post.id!!, AttachmentReferenceType.POST)

    private fun organizationOf(post: Post): PostOrganizationResponse {
        val organization = organizationRepository.findAllByIdIn(listOf(post.organizationId!!)).single()
        return PostOrganizationResponse.from(organization, imageUrlOf(organization.id!!, AttachmentReferenceType.ORGANIZATION))
    }

    private fun imageUrlOf(
        referenceId: UUID,
        referenceType: AttachmentReferenceType,
    ): String = urlOf(attachmentRepository.findAllByReferenceIdAndReferenceType(referenceId, referenceType).single().objectKey)

    private fun urlOf(objectKey: String): String = "https://files.example.com/$objectKey"
}
