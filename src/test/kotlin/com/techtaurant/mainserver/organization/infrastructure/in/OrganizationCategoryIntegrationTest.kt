package com.techtaurant.mainserver.organization.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestOrganizationCategory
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
    @DisplayName("조직 카테고리를 depth·이름 순으로 돌려주고 게시물 수는 하위 카테고리 글까지 센다")
    fun searchCategories_returnsCategoriesWithDescendantPostCount() {
        // Given
        val organizationId = requireNotNull(organizationRepository.saveTestOrganization().id)
        val javaId = dsl.saveTestOrganizationCategory(organizationId, "java")
        val springId = dsl.saveTestOrganizationCategory(organizationId, "java/spring", parentId = javaId)
        dsl.saveTestOrganizationCategory(organizationId, "kotlin")
        savePostIn(javaId)
        savePostIn(springId)
        savePostIn(springId)

        // When & Then
        searchCategories(organizationId, pathPrefix = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.path", contains("java", "kotlin", "java/spring"))
            .body("data.postCount", contains(3, 0, 2))
            .body("data[0].parentId", nullValue())
            .body("data[2].parentId", equalTo(javaId.toString()))
            .body("data[2].name", equalTo("spring"))
            .body("data[2].depth", equalTo(2))
    }

    @Test
    @DisplayName("path를 주면 그 경로로 시작하는 조직 카테고리만 돌려준다")
    fun searchCategories_withPath_returnsMatchingCategoriesOnly() {
        // Given
        val organizationId = requireNotNull(organizationRepository.saveTestOrganization().id)
        val javaId = dsl.saveTestOrganizationCategory(organizationId, "java")
        dsl.saveTestOrganizationCategory(organizationId, "java/spring", parentId = javaId)
        dsl.saveTestOrganizationCategory(organizationId, "kotlin")

        // When & Then
        searchCategories(organizationId, pathPrefix = "java")
            .statusCode(HttpStatus.OK.value())
            .body("data.path", contains("java", "java/spring"))
    }

    @Test
    @DisplayName("같은 경로의 다른 조직·사용자 카테고리와 그 글은 조직 카테고리 목록과 게시물 수에 섞이지 않는다")
    fun searchCategories_sameCategoryPathOfOtherOwners_isNotMixed() {
        // Given
        val organizationId = requireNotNull(organizationRepository.saveTestOrganization().id)
        val otherOrganizationId = requireNotNull(organizationRepository.saveTestOrganization(name = "다른 조직").id)
        val organizationJavaId = dsl.saveTestOrganizationCategory(organizationId, "java")
        val otherOrganizationJavaId = dsl.saveTestOrganizationCategory(otherOrganizationId, "java")
        val userJava = categoryRepository.save(Category(user = author, name = "java", path = "java", depth = 1))
        savePostIn(organizationJavaId)
        savePostIn(otherOrganizationJavaId)
        savePostIn(requireNotNull(userJava.id))
        savePostIn(requireNotNull(userJava.id))

        // When & Then
        searchCategories(organizationId, pathPrefix = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(organizationJavaId.toString()))
            .body("data.postCount", contains(1))
        searchUserCategories(requireNotNull(author.id))
            .statusCode(HttpStatus.OK.value())
            .body("data.id", contains(userJava.id.toString()))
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

    // 게시물 저장은 카테고리 ID만 쓰므로 소유자와 상관없이 ID만 채운 카테고리로 연결한다.
    private fun savePostIn(categoryId: UUID) {
        val categoryReference = Category(user = author, name = "", path = "", depth = 1).apply { id = categoryId }
        postRepository.save(Post(title = "제목", content = "본문", author = author, category = categoryReference))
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
