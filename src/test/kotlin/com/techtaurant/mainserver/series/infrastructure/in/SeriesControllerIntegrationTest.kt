package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.jooq.tables.Posts.Companion.POSTS
import com.techtaurant.mainserver.jooq.tables.Series.Companion.SERIES
import com.techtaurant.mainserver.jooq.tables.SeriesPosts.Companion.SERIES_POSTS
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.enums.OrganizationStatus
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.jooq.DSLContext
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID

@DisplayName("시리즈 생성·수정·삭제 통합 테스트")
class SeriesControllerIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var seriesRepository: SeriesRepository

    @Autowired
    private lateinit var seriesPostRepository: SeriesPostRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var dsl: DSLContext

    @Test
    @DisplayName("조직 ID 없이 만들면 이름 앞뒤 공백을 빼고 본인 개인 시리즈로 저장하고 빈 소개는 저장하지 않는다")
    fun createSeries_withoutOrganization_savesPersonalSeries() {
        // Given
        val owner = userRepository.saveTestUser()

        // When
        val seriesId = createSeries(owner, organizationId = null, title = "  코틀린 입문  ", description = "  ")

        // Then
        val series = requireNotNull(seriesRepository.findById(seriesId))
        assertThat(series.ownerUser?.id).isEqualTo(owner.id)
        assertThat(series.ownerOrganization).isNull()
        assertThat(series.creator.id).isEqualTo(owner.id)
        assertThat(series.title).isEqualTo("코틀린 입문")
        assertThat(series.description).isNull()
    }

    @Test
    @DisplayName("조직 멤버는 조직 시리즈를 만들고, 비멤버는 403, 없는 조직은 404를 받는다")
    fun createSeries_organizationSeries_requiresMember() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val outsider = userRepository.saveTestUser()

        // When
        val seriesId = createSeries(member, organization.id)

        // Then
        val series = requireNotNull(seriesRepository.findById(seriesId))
        assertThat(series.ownerOrganization?.id).isEqualTo(organization.id)
        assertThat(series.ownerUser).isNull()
        assertThat(series.creator.id).isEqualTo(member.id)
        requestCreateSeries(outsider, organization.id, title = "시리즈")
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        requestCreateSeries(member, UUID.randomUUID(), title = "시리즈")
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("시리즈 이름이 비었거나 40자를 넘으면 400을 반환한다")
    fun createAndUpdateSeries_invalidTitle_returnsBadRequest() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = createSeries(owner, organizationId = null)

        // When & Then
        requestCreateSeries(owner, organizationId = null, title = " ")
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
        requestCreateSeries(owner, organizationId = null, title = "가".repeat(41))
            .statusCode(HttpStatus.BAD_REQUEST.value())
        updateSeries(owner, seriesId, mapOf("title" to " "))
            .statusCode(HttpStatus.BAD_REQUEST.value())
        assertThat(requireNotNull(seriesRepository.findById(seriesId)).title).isEqualTo("시리즈")
    }

    @Test
    @DisplayName("개인 시리즈는 주인만 고치고 지우며, 다른 사용자는 403을 받는다")
    fun updateAndDeleteSeries_personalSeries_onlyOwner() {
        // Given
        val owner = userRepository.saveTestUser()
        val otherUser = userRepository.saveTestUser()
        val seriesId = createSeries(owner, organizationId = null)

        // When & Then
        updateSeries(otherUser, seriesId, mapOf("title" to "남이 고친 이름"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))
        deleteSeries(otherUser, seriesId)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))

        updateSeries(owner, seriesId, mapOf("title" to "고친 이름", "description" to "고친 소개")).statusCode(HttpStatus.OK.value())
        val updatedSeries = requireNotNull(seriesRepository.findById(seriesId))
        assertThat(updatedSeries.title).isEqualTo("고친 이름")
        assertThat(updatedSeries.description).isEqualTo("고친 소개")

        deleteSeries(owner, seriesId).statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(dsl.fetchCount(SERIES, SERIES.ID.eq(seriesId))).isZero()
    }

    @Test
    @DisplayName("조직 시리즈는 만든 사람과 관리자가 고치고, 일반 멤버는 고치거나 지울 수 없다")
    fun updateAndDeleteSeries_organizationSeries_creatorAndAdminOnly() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val creator = saveMember(organization, OrganizationRole.MEMBER)
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val seriesId = createSeries(creator, organization.id)

        // When & Then
        updateSeries(creator, seriesId, mapOf("title" to "만든 사람이 고친 이름")).statusCode(HttpStatus.OK.value())
        updateSeries(admin, seriesId, mapOf("description" to "관리자가 고친 소개")).statusCode(HttpStatus.OK.value())
        updateSeries(member, seriesId, mapOf("title" to "멤버가 고친 이름"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))
        deleteSeries(member, seriesId)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))

        val series = requireNotNull(seriesRepository.findById(seriesId))
        assertThat(series.title).isEqualTo("만든 사람이 고친 이름")
        assertThat(series.description).isEqualTo("관리자가 고친 소개")
    }

    @Test
    @DisplayName("만든 사람이 자기 조직 시리즈를 지우면 삭제되고 관리자 삭제 알림은 만들지 않는다")
    fun deleteSeries_creatorDeletesOwnSeries_deletesWithoutNotification() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val creator = saveMember(organization, OrganizationRole.MEMBER)
        val seriesId = createSeries(creator, organization.id)

        // When
        deleteSeries(creator, seriesId).statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(dsl.fetchCount(SERIES, SERIES.ID.eq(seriesId))).isZero()
        getNotifications(creator).body("data.content", hasSize<Any>(0))
    }

    @Test
    @DisplayName("관리자가 남이 만든 조직 시리즈를 지우면 담긴 글은 남고 만든 사람에게 관리자 삭제 알림이 간다")
    fun deleteSeries_adminDeletesOthersSeries_keepsPostsAndNotifiesCreator() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val creator = saveMember(organization, OrganizationRole.MEMBER)
        val seriesId = createSeries(creator, organization.id)
        val postId = postRepository.save(Post(title = "글", content = "본문", author = creator)).id!!
        seriesPostRepository.appendPost(seriesId, postId)

        // When
        deleteSeries(admin, seriesId).statusCode(HttpStatus.NO_CONTENT.value())

        // Then
        assertThat(dsl.fetchCount(SERIES, SERIES.ID.eq(seriesId))).isZero()
        assertThat(dsl.fetchCount(SERIES_POSTS, SERIES_POSTS.SERIES_ID.eq(seriesId))).isZero()
        assertThat(dsl.fetchCount(POSTS, POSTS.ID.eq(postId))).isOne()
        getNotifications(creator)
            .body("data.content", hasSize<Any>(1))
            .body("data.content[0].type", equalTo("CONTENT_DELETED_BY_ADMIN"))
            .body(
                "data.content[0].arguments.targetId",
                containsInAnyOrder(admin.id.toString(), organization.id.toString(), seriesId.toString()),
            )
        getNotifications(admin).body("data.content", hasSize<Any>(0))
    }

    @Test
    @DisplayName("조직을 떠난 만든 사람은 그 조직 시리즈를 고치거나 지울 수 없다")
    fun updateAndDeleteSeries_formerMemberCreator_returnsForbidden() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val creator = saveMember(organization, OrganizationRole.MEMBER)
        val seriesId = createSeries(creator, organization.id)
        organizationMemberRepository.deleteByOrganizationIdAndUserId(requireNotNull(organization.id), requireNotNull(creator.id))

        // When & Then
        updateSeries(creator, seriesId, mapOf("title" to "떠난 뒤 고친 이름"))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        deleteSeries(creator, seriesId)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        assertThat(dsl.fetchCount(SERIES, SERIES.ID.eq(seriesId))).isOne()
    }

    @Test
    @DisplayName("없는 시리즈를 고치거나 지우면 404를 반환한다")
    fun updateAndDeleteSeries_missingSeries_returnsNotFound() {
        // Given
        val user = userRepository.saveTestUser()
        val missingSeriesId = UUID.randomUUID()

        // When & Then
        updateSeries(user, missingSeriesId, mapOf("title" to "이름"))
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(SeriesStatus.SERIES_NOT_FOUND.getCustomStatusCode()))
        deleteSeries(user, missingSeriesId)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(SeriesStatus.SERIES_NOT_FOUND.getCustomStatusCode()))
    }

    private fun saveMember(
        organization: Organization,
        role: OrganizationRole,
    ): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, user, role)
        return user
    }

    private fun createSeries(
        requester: User,
        organizationId: UUID?,
        title: String = "시리즈",
        description: String? = null,
    ): UUID {
        val createdSeriesId =
            requestCreateSeries(requester, organizationId, title, description)
                .statusCode(HttpStatus.CREATED.value())
                .extract()
                .path<String>("data.id")
        return UUID.fromString(createdSeriesId)
    }

    private fun requestCreateSeries(
        requester: User,
        organizationId: UUID?,
        title: String,
        description: String? = null,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(mapOf("organizationId" to organizationId, "title" to title, "description" to description))
            .`when`()
            .post("/api/series")
            .then()

    private fun updateSeries(
        requester: User,
        seriesId: UUID,
        body: Map<String, String>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(body)
            .`when`()
            .patch("/api/series/{seriesId}", seriesId)
            .then()

    private fun deleteSeries(
        requester: User,
        seriesId: UUID,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .delete("/api/series/{seriesId}", seriesId)
            .then()

    private fun getNotifications(recipient: User): ValidatableResponse =
        jwtTokenProvider.requestAs(recipient)
            .`when`()
            .get("/api/notifications")
            .then()
            .statusCode(HttpStatus.OK.value())
}
