package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.jooq.tables.Categories.Companion.CATEGORIES
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestOrganizationCategory
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.jooq.DSLContext
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@DisplayName("카테고리 소유자 제약 테스트")
class CategoryOwnerConstraintTest : IntegrationTest() {
    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var dsl: DSLContext

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var user: User
    private lateinit var organizationId: UUID

    @BeforeEach
    fun saveOwners() {
        user = userRepository.saveTestUser()
        organizationId = requireNotNull(organizationRepository.saveTestOrganization().id)
    }

    @Test
    @DisplayName("소유자 제약과 조직 경로 유니크 인덱스는 검증된 상태로 만들어진다")
    fun ownerConstraintsAndOrganizationPathIndex_areValid() {
        val validatedConstraintNames =
            jdbcTemplate.queryForList(
                "SELECT conname FROM pg_constraint WHERE conrelid = 'categories'::regclass AND convalidated",
                String::class.java,
            )
        val isOrganizationPathIndexValid =
            jdbcTemplate.queryForObject(
                "SELECT indisvalid AND indisunique FROM pg_index WHERE indexrelid = to_regclass('uk_categories_organization_id_path')",
                Boolean::class.java,
            )

        assertThat(validatedConstraintNames)
            .contains("fk_categories_organization_id", "ck_categories_single_owner", "categories_user_path_unique")
        assertThat(isOrganizationPathIndexValid).isTrue()
    }

    @Test
    @DisplayName("사용자 카테고리는 지금처럼 같은 사용자가 같은 경로를 두 번 가질 수 없다")
    fun userCategory_duplicatePath_isRejected() {
        // Given
        categoryRepository.save(Category(user = user, name = "java", path = "java", depth = 1))

        // When & Then
        assertThatThrownBy { categoryRepository.save(Category(user = user, name = "java", path = "java", depth = 1)) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Test
    @DisplayName("사용자와 조직은 같은 경로를 각각 가질 수 있고, 사용자 카테고리 조회에는 조직 카테고리가 섞이지 않는다")
    fun sameCategoryPath_userAndOrganization_areKeptApart() {
        // Given
        val userJava = categoryRepository.save(Category(user = user, name = "java", path = "java", depth = 1))
        dsl.saveTestOrganizationCategory(organizationId, "java")

        // When
        val foundByPath = categoryRepository.findByUserAndPath(user, "java")
        val userCategories = categoryRepository.findByUserId(requireNotNull(user.id))

        // Then
        assertThat(foundByPath?.id).isEqualTo(userJava.id)
        assertThat(userCategories.map { it.id }).containsExactly(userJava.id)
    }

    @Test
    @DisplayName("같은 조직은 같은 경로를 두 번 가질 수 없다")
    fun organizationCategory_duplicatePath_isRejected() {
        // Given
        dsl.saveTestOrganizationCategory(organizationId, "java")

        // When & Then
        assertThatThrownBy { dsl.saveTestOrganizationCategory(organizationId, "java") }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    @Test
    @DisplayName("소유자가 없거나 사용자와 조직을 모두 가진 카테고리는 저장할 수 없다")
    fun category_withoutSingleOwner_isRejected() {
        assertThatThrownBy { insertCategory(userId = null, organizationId = null) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
        assertThatThrownBy { insertCategory(userId = user.id, organizationId = organizationId) }
            .isInstanceOf(DataIntegrityViolationException::class.java)
    }

    private fun insertCategory(
        userId: UUID?,
        organizationId: UUID?,
    ) {
        val now = Instant.now().atOffset(ZoneOffset.UTC)
        dsl.insertInto(CATEGORIES)
            .set(CATEGORIES.ID, UUID.randomUUID())
            .set(CATEGORIES.USER_ID, userId)
            .set(CATEGORIES.ORGANIZATION_ID, organizationId)
            .set(CATEGORIES.NAME, "java")
            .set(CATEGORIES.PATH, "java")
            .set(CATEGORIES.DEPTH, 1)
            .set(CATEGORIES.CREATED_AT_UTC, now)
            .set(CATEGORIES.UPDATED_AT_UTC, now)
            .execute()
    }
}
