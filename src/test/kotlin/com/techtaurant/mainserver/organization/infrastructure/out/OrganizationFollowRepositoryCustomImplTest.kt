package com.techtaurant.mainserver.organization.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.OrganizationFollow
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("조직 팔로우 저장소 통합 테스트")
class OrganizationFollowRepositoryCustomImplTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationFollowRepository: OrganizationFollowRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("사용자를 지우면 그 사용자의 팔로우도 함께 지워진다")
    fun followIsDeletedWhenUserIsDeleted() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val user = userRepository.saveTestUser()
        organizationFollowRepository.saveIfAbsent(OrganizationFollow(organization = organization, user = user))

        // When
        userRepository.delete(user)

        // Then
        assertThat(organizationFollowRepository.countByOrganizationId(organization.id!!)).isZero()
    }

    @Test
    @DisplayName("조직을 지우면 그 조직의 팔로우도 함께 지워진다")
    fun followIsDeletedWhenOrganizationIsDeleted() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val user = userRepository.saveTestUser()
        organizationFollowRepository.saveIfAbsent(OrganizationFollow(organization = organization, user = user))

        // When
        jdbcTemplate.update("DELETE FROM organizations WHERE id = ?", organization.id)

        // Then
        assertThat(organizationFollowRepository.existsByOrganizationIdAndUserId(organization.id!!, user.id!!)).isFalse()
    }
}
