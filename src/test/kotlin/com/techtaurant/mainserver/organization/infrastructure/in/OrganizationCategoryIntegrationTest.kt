package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("조직 카테고리 조회 통합 테스트")
class OrganizationCategoryIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var dsl: DSLContext

    private lateinit var author: User

    @BeforeEach
    fun saveAuthor() {
        author = userRepository.saveTestUser()
    }

    @Test
    @DisplayName("조직 글이 쓰는 카테고리와 상위 카테고리를 depth·이름 순으로 돌려주고 게시물 수는 하위 카테고리 글까지 센다")
    fun searchCategories_returnsUsedCategoriesAndAncestorsWithDescendantPostCount() {
        // Given
        val organizationId = requireNotNull(organizationRepository.saveTestOrganization().id)
        val java = saveCategory("java")
        val spring = saveCategory("java/spring", parent = java)
        val batch = saveCategory("java/spring/batch", parent = spring)
        val kotlin = saveCategory("kotlin")
        saveCategory("rust")
        savePostIn(java, organizationId)
        savePostIn(batch, organizationId)
        savePostIn(batch, organizationId)
        savePostIn(kotlin, organizationId)

        // When & Then
        searchCategories(organizationId, pathPrefix = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.path", contains("java", "kotlin", "java/spring", "java/spring/batch"))
            .body("data.postCount", contains(3, 1, 2, 2))
            .body("data[0].parentId", nullValue())
            .body("data[2].parentId", equalTo(java.id.toString()))
            .body("data[2].name", equalTo("spring"))
            .body("data[2].depth", equalTo(2))
    }

    @Test
    @DisplayName("path를 주면 그 경로로 시작하는 조직 카테고리만 돌려준다")
    fun searchCategories_withPath_returnsMatchingCategoriesOnly() {
        // Given
        val organizationId = requireNotNull(organizationRepository.saveTestOrganization().id)
        savePostIn(saveCategory("java/spring", parent = saveCategory("java")), organizationId)
        savePostIn(saveCategory("kotlin"), organizationId)

        // When & Then
        searchCategories(organizationId, pathPrefix = "java")
            .statusCode(HttpStatus.OK.value())
            .body("data.path", contains("java", "java/spring"))
    }

    @Test
    @DisplayName("같은 카테고리를 쓰는 다른 조직·사용자의 글은 조직과 사용자의 게시물 수에 섞이지 않는다")
    fun searchCategories_sharedCategory_countsOnlyOwnPosts() {
        // Given
        val organizationId = requireNotNull(organizationRepository.saveTestOrganization().id)
        val otherOrganizationId = requireNotNull(organizationRepository.saveTestOrganization(name = "다른 조직").id)
        val java = saveCategory("java")
        savePostIn(java, organizationId)
        savePostIn(java, otherOrganizationId)
        savePostIn(saveCategory("kotlin"), otherOrganizationId)
        savePostIn(java, organizationId = null)
        savePostIn(java, organizationId = null)

        // When & Then
        searchCategories(organizationId, pathPrefix = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(java.id.toString()))
            .body("data.postCount", contains(1))
        searchUserCategories(requireNotNull(author.id))
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(java.id.toString()))
            .body("data.postCount", contains(2))
    }

    @Test
    @DisplayName("카테고리가 없는 조직은 빈 목록을 돌려준다")
    fun searchCategories_organizationWithoutCategories_returnsEmptyList() {
        // Given
        val organizationId = requireNotNull(organizationRepository.saveTestOrganization().id)

        // When & Then
        searchCategories(organizationId, pathPrefix = null)
            .statusCode(HttpStatus.OK.value())
            .body("data", empty<Any>())
    }

    @Test
    @DisplayName("없는 조직의 카테고리를 조회하면 404를 반환한다")
    fun searchCategories_missingOrganization_returnsNotFound() {
        // When & Then
        searchCategories(UUID.randomUUID(), pathPrefix = null)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    private fun saveCategory(
        path: String,
        parent: Category? = null,
    ): Category =
        categoryRepository.saveIfAbsent(
            Category(name = path.substringAfterLast("/"), path = path, depth = path.split("/").size, parent = parent),
        )

    // 조직 글 작성은 아직 없으므로 저장한 글에 발행 조직을 직접 채운다.
    private fun savePostIn(
        category: Category,
        organizationId: UUID?,
    ) {
        val post = postRepository.save(Post(title = "제목", content = "본문", author = author, category = category))
        dsl.update(POSTS).set(POSTS.ORGANIZATION_ID, organizationId).where(POSTS.ID.eq(post.id)).execute()
    }

    private fun searchCategories(
        organizationId: UUID,
        pathPrefix: String?,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(null)
            .apply { pathPrefix?.let { queryParam("path", it) } }
            .`when`()
            .get("/open-api/organizations/{organizationId}/categories", organizationId)
            .then()

    private fun searchUserCategories(userId: UUID): ValidatableResponse =
        jwtTokenProvider.requestAs(null)
            .`when`()
            .get("/open-api/users/{userId}/categories", userId)
            .then()
}
