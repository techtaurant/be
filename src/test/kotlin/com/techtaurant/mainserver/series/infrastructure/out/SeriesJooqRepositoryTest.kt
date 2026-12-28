package com.techtaurant.mainserver.series.infrastructure.out

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import java.util.UUID

@DisplayName("시리즈 저장소 통합 테스트")
class SeriesJooqRepositoryTest : IntegrationTest() {
    @Autowired
    private lateinit var seriesRepository: SeriesRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Test
    @DisplayName("저장한 개인 시리즈는 식별자로 조회하면 UUIDv7 식별자와 만든 사람, 이름, 소개가 복원된다")
    fun savedUserSeriesIsFoundById() {
        // Given
        val owner = userRepository.saveTestUser()

        // When
        val savedSeries =
            seriesRepository.save(
                Series(creator = owner, organizationId = null, title = "JVM 혼자 공부하기", description = "바이트코드부터 GC까지"),
            )

        // Then
        val foundSeries = seriesRepository.findById(savedSeries.id!!)!!
        assertThat(foundSeries.id!!.version()).isEqualTo(7)
        assertThat(foundSeries.organizationId).isNull()
        assertThat(foundSeries.creator.id).isEqualTo(owner.id)
        assertThat(foundSeries.title).isEqualTo("JVM 혼자 공부하기")
        assertThat(foundSeries.description).isEqualTo("바이트코드부터 GC까지")
    }

    @Test
    @DisplayName("저장한 조직 시리즈는 식별자로 조회하면 조직과 만든 사람이 복원되고 소개가 없으면 null이다")
    fun savedOrganizationSeriesIsFoundById() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val creator = userRepository.saveTestUser()

        // When
        val savedSeries =
            seriesRepository.save(
                Series(creator = creator, organizationId = organization.id!!, title = "분기 회고", description = null),
            )

        // Then
        val foundSeries = seriesRepository.findById(savedSeries.id!!)!!
        assertThat(foundSeries.organizationId).isEqualTo(organization.id)
        assertThat(foundSeries.creator.id).isEqualTo(creator.id)
        assertThat(foundSeries.description).isNull()
    }

    @Test
    @DisplayName("이미 저장한 시리즈를 다시 저장하면 이름과 소개가 바뀌고 생성 시각은 유지된다")
    fun resavedSeriesUpdatesTitleAndDescription() {
        // Given
        val owner = userRepository.saveTestUser()
        val savedSeries =
            seriesRepository.save(Series(creator = owner, organizationId = null, title = "처음 이름", description = null))
        val createdAt = seriesRepository.findById(savedSeries.id!!)!!.createdAt

        // When
        savedSeries.title = "바뀐 이름"
        savedSeries.description = "바뀐 소개"
        seriesRepository.save(savedSeries)

        // Then
        val foundSeries = seriesRepository.findById(savedSeries.id!!)!!
        assertThat(foundSeries.title).isEqualTo("바뀐 이름")
        assertThat(foundSeries.description).isEqualTo("바뀐 소개")
        assertThat(foundSeries.createdAt).isEqualTo(createdAt)
    }

    @Test
    @DisplayName("존재하지 않는 조직을 지정하면 시리즈를 저장할 수 없다")
    fun saveSeries_unknownOrganization_violatesForeignKey() {
        val creator = userRepository.saveTestUser()

        assertThatThrownBy {
            seriesRepository.save(Series(creator = creator, organizationId = UUID.randomUUID(), title = "분기 회고", description = null))
        }.isInstanceOf(DataIntegrityViolationException::class.java)
            .hasMessageContaining("series_organization_id_fkey")
    }

    @Test
    @DisplayName("만든 사용자가 삭제되면 개인 시리즈와 조직 시리즈도 삭제된다")
    fun deleteCreator_removesPersonalAndOrganizationSeries() {
        val creator = userRepository.saveTestUser()
        val organization = organizationRepository.saveTestOrganization()
        val personal = seriesRepository.save(Series(creator = creator, organizationId = null, title = "공부 기록", description = null))
        val shared =
            seriesRepository.save(
                Series(creator = creator, organizationId = organization.id!!, title = "분기 회고", description = null),
            )

        userRepository.delete(creator)

        assertThat(seriesRepository.findById(personal.id!!)).isNull()
        assertThat(seriesRepository.findById(shared.id!!)).isNull()
    }
}
