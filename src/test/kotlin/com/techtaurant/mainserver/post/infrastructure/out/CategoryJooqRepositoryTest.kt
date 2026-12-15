package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@DisplayName("카테고리 저장소 통합 테스트")
class CategoryJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var categoryRepository: CategoryRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var transactionTemplate: TransactionTemplate

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("같은 경로를 다시 저장하면 새로 만들지 않고 있는 카테고리를 돌려준다")
    fun saveIfAbsent_existingPath_returnsExistingCategory() {
        // Given
        val java = categoryRepository.saveIfAbsent(Category(name = "java", path = "java", depth = 1))

        // When
        val savedAgain = categoryRepository.saveIfAbsent(Category(name = "java", path = "java", depth = 1))

        // Then
        assertThat(savedAgain.id).isEqualTo(java.id)
        assertThat(countCategories()).isEqualTo(1)
    }

    @Test
    @DisplayName("다른 트랜잭션이 같은 경로를 저장하고 아직 커밋하지 않았으면 기다렸다가 그 카테고리를 돌려준다")
    fun saveIfAbsent_concurrentUncommittedPath_returnsCommittedCategory() {
        // Given
        val isFirstSaved = CountDownLatch(1)
        val canCommitFirst = CountDownLatch(1)
        val firstSave =
            CompletableFuture.supplyAsync {
                transactionTemplate.execute {
                    val saved = categoryRepository.saveIfAbsent(Category(name = "java", path = "java", depth = 1))
                    isFirstSaved.countDown()
                    canCommitFirst.await(WAIT_SECONDS, TimeUnit.SECONDS)
                    saved.id
                }
            }
        assertThat(isFirstSaved.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue()

        // When
        val secondSave =
            CompletableFuture.supplyAsync {
                transactionTemplate.execute {
                    categoryRepository.saveIfAbsent(Category(name = "java", path = "java", depth = 1)).id
                }
            }
        waitUntilBlockedByLock()
        canCommitFirst.countDown()

        // Then
        assertThat(secondSave.get(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo(firstSave.get(WAIT_SECONDS, TimeUnit.SECONDS))
        assertThat(countCategories()).isEqualTo(1)
    }

    @Test
    @DisplayName("이전 버전이 사용자 ID를 남긴 카테고리도 사용자를 지울 때 함께 지워지지 않는다")
    fun deleteUser_keepsSharedCategory() {
        // Given
        val user = userRepository.saveTestUser()
        categoryRepository.saveIfAbsent(Category(name = "java", path = "java", depth = 1))
        jdbcTemplate.update("UPDATE categories SET user_id = ?", user.id)

        // When
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.id)

        // Then
        assertThat(categoryRepository.findByPath("java")).isNotNull
    }

    private fun waitUntilBlockedByLock() {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS)
        while (System.nanoTime() < deadline) {
            val waitingCount =
                jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() AND wait_event_type = 'Lock'",
                    Int::class.java,
                )
            if (waitingCount == 1) return
            Thread.sleep(POLL_MILLIS)
        }
        error("두 번째 저장이 첫 번째 트랜잭션을 기다리지 않았다")
    }

    private fun countCategories(): Int? = jdbcTemplate.queryForObject("SELECT count(*) FROM categories", Int::class.java)

    private companion object {
        const val WAIT_SECONDS = 10L
        const val POLL_MILLIS = 20L
    }
}
