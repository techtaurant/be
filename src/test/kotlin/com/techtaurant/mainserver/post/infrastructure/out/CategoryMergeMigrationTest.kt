package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import org.assertj.core.api.Assertions.assertThat
import org.flywaydb.core.Flyway
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import java.util.UUID

@DisplayName("같은 경로 카테고리 병합 마이그레이션 테스트")
class CategoryMergeMigrationTest : IntegrationTest() {
    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Value("\${spring.datasource.url}")
    private lateinit var datasourceUrl: String

    @Value("\${spring.datasource.username}")
    private lateinit var username: String

    @Value("\${spring.datasource.password}")
    private lateinit var password: String

    private lateinit var migrationDataSource: DriverManagerDataSource
    private lateinit var migrationJdbcTemplate: JdbcTemplate

    @BeforeEach
    fun createDatabaseBeforeMerge() {
        dropMigrationDatabase()
        jdbcTemplate.execute("CREATE DATABASE $MIGRATION_DATABASE")
        migrationDataSource =
            DriverManagerDataSource(datasourceUrl.replace("/techtaurant_test", "/$MIGRATION_DATABASE"), username, password)
        migrationJdbcTemplate = JdbcTemplate(migrationDataSource)
        migrateTo(VERSION_BEFORE_MERGE)
    }

    @AfterEach
    fun dropMigrationDatabase() {
        jdbcTemplate.execute("DROP DATABASE IF EXISTS $MIGRATION_DATABASE WITH (FORCE)")
    }

    @Test
    @DisplayName("사용자마다 있던 같은 경로의 카테고리를 먼저 만든 행으로 합치고 글과 하위 카테고리를 옮긴다")
    fun mergeCategories_movesPostsAndChildrenToEarliestCategory() {
        // Given
        val firstUser = insertUser()
        val secondUser = insertUser()
        val firstJava = insertCategory(firstUser, "java", createdDay = 1)
        val secondJava = insertCategory(secondUser, "java", createdDay = 2)
        val secondSpring = insertCategory(secondUser, "java/spring", createdDay = 2, parentId = secondJava)
        val firstSpring = insertCategory(firstUser, "java/spring", createdDay = 3, parentId = firstJava)
        val secondKotlin = insertCategory(secondUser, "kotlin", createdDay = 2)
        val postCategories =
            mapOf(
                insertPost(firstUser, firstJava) to firstJava,
                insertPost(secondUser, secondJava) to firstJava,
                insertPost(firstUser, firstSpring) to secondSpring,
                insertPost(secondUser, secondSpring) to secondSpring,
                insertPost(secondUser, secondKotlin) to secondKotlin,
                insertPost(secondUser, categoryId = null) to null,
            )
        val updatedAtBefore = postUpdatedAts()

        // When
        migrateTo(MERGE_VERSION)

        // Then
        val parentIdsByCategoryId =
            migrationJdbcTemplate.query("SELECT id, parent_id FROM categories") { row, _ ->
                row.getObject("id", UUID::class.java) to row.getObject("parent_id", UUID::class.java)
            }.toMap()
        assertThat(parentIdsByCategoryId)
            .containsExactlyInAnyOrderEntriesOf(mapOf(firstJava to null, secondSpring to firstJava, secondKotlin to null))
        val mergedPostCategories =
            migrationJdbcTemplate.query("SELECT id, category_id FROM posts") { row, _ ->
                row.getObject("id", UUID::class.java) to row.getObject("category_id", UUID::class.java)
            }.toMap()
        assertThat(mergedPostCategories).containsExactlyInAnyOrderEntriesOf(postCategories)
        assertThat(postUpdatedAts()).isEqualTo(updatedAtBefore)
    }

    private fun migrateTo(version: String) {
        Flyway.configure()
            .dataSource(migrationDataSource)
            .locations("classpath:db/migration")
            .configuration(mapOf("flyway.postgresql.transactional.lock" to "false"))
            .target(version)
            .load()
            .migrate()
    }

    private fun postUpdatedAts(): Map<UUID, String> =
        migrationJdbcTemplate.query("SELECT id, updated_at_utc::text AS updated_at FROM posts") { row, _ ->
            row.getObject("id", UUID::class.java) to row.getString("updated_at")
        }.toMap()

    private fun insertUser(): UUID {
        val id = UUID.randomUUID()
        migrationJdbcTemplate.update(
            "INSERT INTO users (id, name, email, provider, identifier, role, profile_image_url) " +
                "VALUES (?, ?, ?, 'GOOGLE', ?, 'USER', '')",
            id,
            id.toString(),
            "$id@example.com",
            id.toString(),
        )
        return id
    }

    private fun insertCategory(
        userId: UUID,
        path: String,
        createdDay: Int,
        parentId: UUID? = null,
    ): UUID {
        val id = UUID.randomUUID()
        migrationJdbcTemplate.update(
            "INSERT INTO categories (id, user_id, name, path, depth, parent_id, created_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, make_timestamp(2026, 1, ?, 0, 0, 0))",
            id,
            userId,
            path.substringAfterLast("/"),
            path,
            path.split("/").size,
            parentId,
            createdDay,
        )
        return id
    }

    private fun insertPost(
        authorId: UUID,
        categoryId: UUID?,
    ): UUID {
        val id = UUID.randomUUID()
        migrationJdbcTemplate.update(
            "INSERT INTO posts (id, title, content, author_id, category_id) VALUES (?, '제목', '본문', ?, ?)",
            id,
            authorId,
            categoryId,
        )
        return id
    }

    private companion object {
        const val MIGRATION_DATABASE = "category_merge_test"
        const val VERSION_BEFORE_MERGE = "57"
        const val MERGE_VERSION = "58"
    }
}
