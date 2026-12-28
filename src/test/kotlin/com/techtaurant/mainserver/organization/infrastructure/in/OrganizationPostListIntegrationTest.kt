package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentStatus
import com.techtaurant.mainserver.attachment.infrastructure.out.AttachmentRepository
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestAttachment
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestOrganizationCategory
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@DisplayName("조직 글 목록과 글 응답의 조직 정보 통합 테스트")
class OrganizationPostListIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var dsl: DSLContext

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @BeforeEach
    fun stubS3() {
        doReturn(LOGO_URL).`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("조직 글 목록은 그 조직 글만 조직 정보와 함께 돌려주고, 글 상세에도 조직 정보가 붙는다")
    fun getOrganizationPosts_returnsOnlyOrganizationPostsWithOrganization() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        saveLogo(organization)
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른 조직")
        val author = saveMember(organization)
        organizationMemberRepository.saveTestMember(otherOrganization, author, OrganizationRole.MEMBER)
        val organizationPostId = createPost(author, organization.id)
        createPost(author, otherOrganization.id)
        val personalPostId = createPost(author, null)

        // When & Then
        getOrganizationPosts(organization.id!!, viewer = null)
            .body("data.content.id", contains(organizationPostId.toString()))
            .body("data.content[0].organization.id", equalTo(organization.id.toString()))
            .body("data.content[0].organization.name", equalTo(organization.name))
            .body("data.content[0].organization.logoUrl", equalTo(LOGO_URL))
        getPostDetail(organizationPostId)
            .body("data.organization.id", equalTo(organization.id.toString()))
            .body("data.organization.logoUrl", equalTo(LOGO_URL))
        getPostDetail(personalPostId).body("data.organization", nullValue())
    }

    @Test
    @DisplayName("조직 글 목록은 카테고리와 기간으로 거르고 커서로 다음 페이지를 이어 준다")
    fun getOrganizationPosts_filtersByCategoryAndPeriodWithCursor() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = saveMember(organization)
        val categoryId = dsl.saveTestOrganizationCategory(requireNotNull(organization.id), "backend")
        val oldCategoryPostId =
            createPost(author, organization.id, categoryPath = "backend", createdAt = Instant.now().minus(30, ChronoUnit.DAYS))
        val firstCategoryPostId = createPost(author, organization.id, categoryPath = "backend")
        val secondCategoryPostId = createPost(author, organization.id, categoryPath = "backend")
        createPost(author, organization.id)

        // When & Then
        getOrganizationPosts(organization.id!!, viewer = null, "categoryId" to categoryId, "period" to "WEEK")
            .body("data.content.id", contains(secondCategoryPostId.toString(), firstCategoryPostId.toString()))
        val nextCursor =
            getOrganizationPosts(organization.id!!, viewer = null, "categoryId" to categoryId, "size" to 2)
                .body("data.content.id", contains(secondCategoryPostId.toString(), firstCategoryPostId.toString()))
                .body("data.hasNext", equalTo(true))
                .extract()
                .path<String>("data.nextCursor")
        getOrganizationPosts(organization.id!!, viewer = null, "categoryId" to categoryId, "size" to 2, "cursor" to nextCursor)
            .body("data.content.id", contains(oldCategoryPostId.toString()))
            .body("data.hasNext", equalTo(false))
    }

    @Test
    @DisplayName("상위 카테고리로 거르면 하위 카테고리 글까지 주고 이름이 비슷한 카테고리 글은 주지 않는다")
    fun getOrganizationPosts_parentCategory_includesDescendantCategoryPosts() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = saveMember(organization)
        val javaCategoryId = dsl.saveTestOrganizationCategory(requireNotNull(organization.id), "java")
        val javaPostId = createPost(author, organization.id, categoryPath = "java")
        val springPostId = createPost(author, organization.id, categoryPath = "java/spring")
        createPost(author, organization.id, categoryPath = "java2")

        // When & Then
        getOrganizationPosts(organization.id!!, viewer = null, "categoryId" to javaCategoryId)
            .body("data.content.id", containsInAnyOrder(javaPostId.toString(), springPostId.toString()))
    }

    @Test
    @DisplayName("없는 카테고리나 경로가 같은 다른 조직의 카테고리로 거르면 빈 목록을 준다")
    fun getOrganizationPosts_missingOrOtherOwnersCategory_returnsEmptyList() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        createPost(saveMember(organization), organization.id, categoryPath = "java")
        val otherOrganization = organizationRepository.saveTestOrganization(name = "다른 조직")
        val otherOwnersCategoryId = dsl.saveTestOrganizationCategory(requireNotNull(otherOrganization.id), "java")

        // When & Then
        listOf(UUID.randomUUID(), otherOwnersCategoryId).forEach { categoryId ->
            getOrganizationPosts(organization.id!!, viewer = null, "categoryId" to categoryId)
                .body("data.content", empty<Any>())
        }
    }

    @Test
    @DisplayName("글이 하위 카테고리에만 있어도 상위 카테고리로 거르면 그 글을 준다")
    fun getOrganizationPosts_postsOnlyInDescendantCategory_returnsDescendantCategoryPosts() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = saveMember(organization)
        val javaCategoryId = dsl.saveTestOrganizationCategory(requireNotNull(organization.id), "java")
        val springPostId = createPost(author, organization.id, categoryPath = "java/spring")

        // When & Then
        getOrganizationPosts(organization.id!!, viewer = null, "categoryId" to javaCategoryId)
            .body("data.content.id", contains(springPostId.toString()))
    }

    @Test
    @DisplayName("하위 카테고리 글이 섞여도 다음 페이지를 빠지거나 겹치는 글 없이 이어 준다")
    fun getOrganizationPosts_descendantCategoryPostsWithCursor_continuesWithoutGapOrDuplicate() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = saveMember(organization)
        val javaCategoryId = dsl.saveTestOrganizationCategory(requireNotNull(organization.id), "java")
        val oldestSpringPostId = createPost(author, organization.id, categoryPath = "java/spring")
        val javaPostId = createPost(author, organization.id, categoryPath = "java")
        val latestSpringPostId = createPost(author, organization.id, categoryPath = "java/spring")

        // When & Then
        val nextCursor =
            getOrganizationPosts(organization.id!!, viewer = null, "categoryId" to javaCategoryId, "size" to 2)
                .body("data.content.id", contains(latestSpringPostId.toString(), javaPostId.toString()))
                .body("data.hasNext", equalTo(true))
                .extract()
                .path<String>("data.nextCursor")
        getOrganizationPosts(organization.id!!, viewer = null, "categoryId" to javaCategoryId, "size" to 2, "cursor" to nextCursor)
            .body("data.content.id", contains(oldestSpringPostId.toString()))
            .body("data.hasNext", equalTo(false))
    }

    @Test
    @DisplayName("조직 글 목록은 보는 사람이 차단한 작성자 글을 빼고, 비공개 글은 작성자 본인에게만 보여 준다")
    fun getOrganizationPosts_excludesBannedAuthorAndOthersPrivatePosts() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val author = saveMember(organization)
        val bannedAuthor = saveMember(organization)
        val viewer = userRepository.saveTestUser()
        val publicPostId = createPost(author, organization.id)
        val privatePostId = createPost(author, organization.id, status = "PRIVATE")
        val bannedAuthorPostId = createPost(bannedAuthor, organization.id)
        banUser(viewer, bannedAuthor)

        // When & Then
        getOrganizationPosts(organization.id!!, viewer = viewer)
            .body("data.content.id", contains(publicPostId.toString()))
        getOrganizationPosts(organization.id!!, viewer = author)
            .body("data.content.id", contains(bannedAuthorPostId.toString(), privatePostId.toString(), publicPostId.toString()))
    }

    @Test
    @DisplayName("없는 조직의 글 목록을 조회하면 404를 반환한다")
    fun getOrganizationPosts_unknownOrganization_returnsNotFound() {
        jwtTokenProvider.requestAs(null)
            .`when`()
            .get("/open-api/organizations/{organizationId}/posts", UUID.randomUUID())
            .then()
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    private fun saveMember(organization: Organization): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, user, OrganizationRole.MEMBER)
        return user
    }

    private fun saveLogo(organization: Organization) {
        val logo =
            attachmentRepository.saveTestAttachment(
                referenceId = organization.id,
                objectKey = "organizations/${organization.id}/logo.png",
                status = AttachmentStatus.CONFIRMED,
            )
        organization.logoAttachmentId = logo.id
        organizationRepository.save(organization)
    }

    private fun createPost(
        writer: User,
        organizationId: UUID?,
        categoryPath: String? = null,
        status: String = "PUBLISHED",
        createdAt: Instant? = null,
    ): UUID {
        val requestBody =
            mapOf(
                "title" to "조직 글",
                "content" to "본문",
                "organizationId" to organizationId,
                "categoryPath" to categoryPath,
                "status" to status,
                "createdAt" to createdAt?.toString(),
            )
        val createdPostId =
            jwtTokenProvider.requestAs(writer)
                .contentType(ContentType.JSON)
                .body(requestBody)
                .`when`()
                .post("/api/posts")
                .then()
                .statusCode(HttpStatus.CREATED.value())
                .extract()
                .path<String>("data.id")
        return UUID.fromString(createdPostId)
    }

    private fun banUser(
        requester: User,
        target: User,
    ) {
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .post("/api/users/{targetUserId}/ban", target.id)
            .then()
            .statusCode(HttpStatus.CREATED.value())
    }

    private fun getOrganizationPosts(
        organizationId: UUID,
        viewer: User?,
        vararg queryParams: Pair<String, Any>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(viewer)
            .queryParams(queryParams.toMap())
            .`when`()
            .get("/open-api/organizations/{organizationId}/posts", organizationId)
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun getPostDetail(postId: UUID): ValidatableResponse =
        jwtTokenProvider.requestAs(null)
            .`when`()
            .get("/open-api/posts/{postId}", postId)
            .then()
            .statusCode(HttpStatus.OK.value())

    companion object {
        private const val LOGO_URL = "https://cdn.example.com/organizations/logo.png"
    }
}
