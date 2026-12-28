package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.attachment.application.S3StorageService
import com.techtaurant.mainserver.attachment.enums.AttachmentReferenceType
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
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.enums.UserStatus
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.doReturn
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.UUID

@DisplayName("사용자·조직 시리즈 목록과 시리즈 상세 통합 테스트")
class SeriesReadOpenApiIntegrationTest : IntegrationTest() {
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
    private lateinit var attachmentRepository: AttachmentRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @MockitoBean
    private lateinit var s3StorageService: S3StorageService

    @BeforeEach
    fun stubS3() {
        doReturn(COVER_URL).`when`(s3StorageService).generatePresignedDownloadUrl(anyString(), anyLong())
    }

    @Test
    @DisplayName("사용자 시리즈 목록은 비공개 글을 주인에게만 세고, 보이는 글이 없는 시리즈는 주인에게만 최근 업데이트 순으로 보여 준다")
    fun getUserSeries_hidesEmptySeriesAndPrivatePostsFromOthers() {
        // Given
        val owner = userRepository.saveTestUser()
        val visitor = userRepository.saveTestUser()
        val emptySeriesId = saveSeries(owner, organization = null)
        val privateOnlySeriesId = saveSeries(owner, organization = null)
        val filledSeriesId = saveSeries(owner, organization = null)
        seriesPostRepository.appendPost(privateOnlySeriesId, savePost(owner, status = PostStatusEnum.PRIVATE))
        val coverPostId = savePost(owner)
        saveThumbnail(coverPostId)
        listOf(coverPostId, savePost(owner, status = PostStatusEnum.PRIVATE), savePost(owner))
            .forEach { seriesPostRepository.appendPost(filledSeriesId, it) }

        // When & Then
        getUserSeries(owner.id!!, viewer = owner)
            .body("data.id", contains(filledSeriesId.toString(), privateOnlySeriesId.toString(), emptySeriesId.toString()))
            .body("data.postCount", contains(3, 1, 0))
            .body("data.canEdit", contains(true, true, true))
            .body("data.canDelete", contains(true, true, true))
            .body("data[0].coverImageUrls", contains(COVER_URL))
            .body("data[0].creatorId", equalTo(owner.id.toString()))
        listOf(visitor, null).forEach { viewer ->
            getUserSeries(owner.id!!, viewer)
                .body("data.id", contains(filledSeriesId.toString()))
                .body("data[0].postCount", equalTo(2))
                .body("data[0].canEdit", equalTo(false))
                .body("data[0].canDelete", equalTo(false))
        }
        getUserSeries(UUID.randomUUID(), viewer = null)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(UserStatus.USER_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("같은 사용자가 만든 개인 시리즈와 조직 시리즈는 각각 해당 목록에만 나온다")
    fun getSeriesLists_sameCreator_separatesPersonalAndOrganizationSeries() {
        val organization = organizationRepository.saveTestOrganization()
        val creator = saveMember(organization, OrganizationRole.MEMBER)
        val personalId = saveSeries(creator, organization = null)
        val organizationSeriesId = saveSeries(creator, organization)

        getUserSeries(creator.id!!, creator).body("data.id", contains(personalId.toString()))
        getOrganizationSeries(organization.id!!, creator).body("data.id", contains(organizationSeriesId.toString()))
    }

    @Test
    @DisplayName("조직 시리즈 목록은 빈 시리즈를 그 조직 멤버에게만 보여 주고, 수정은 생성자에게만, 삭제는 생성자와 관리자에게 허용한다")
    fun getOrganizationSeries_showsEmptySeriesToMembersOnly() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val admin = saveMember(organization, OrganizationRole.ADMIN)
        val creator = saveMember(organization, OrganizationRole.MEMBER)
        val otherMember = saveMember(organization, OrganizationRole.MEMBER)
        val outsider = userRepository.saveTestUser()
        val emptySeriesId = saveSeries(creator, organization)
        val filledSeriesId = saveSeries(creator, organization)
        seriesPostRepository.appendPost(filledSeriesId, savePost(otherMember, organization.id))

        // When & Then
        listOf(admin, creator, otherMember).forEach { member ->
            val canEdit = member == creator
            val canDelete = member == creator || member == admin
            getOrganizationSeries(organization.id!!, member)
                .body("data.id", contains(filledSeriesId.toString(), emptySeriesId.toString()))
                .body("data.canEdit", contains(canEdit, canEdit))
                .body("data.canDelete", contains(canDelete, canDelete))
                .body("data[0].creatorName", equalTo(creator.name))
        }
        getSeriesDetail(filledSeriesId, admin)
            .body("data.canEdit", equalTo(false))
            .body("data.canDelete", equalTo(true))
            .body("data.canEditPosts", equalTo(true))
        listOf(outsider, null).forEach { viewer ->
            getOrganizationSeries(organization.id!!, viewer).body("data.id", contains(filledSeriesId.toString()))
        }
        getOrganizationSeries(UUID.randomUUID(), viewer = null)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("시리즈 상세는 바꾼 순서대로 글을 돌려주고, 비공개 글은 쓴 사람에게만 담는다")
    fun getSeriesDetail_returnsPostsInSeriesOrderWithoutOthersPrivatePosts() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val creator = saveMember(organization, OrganizationRole.MEMBER)
        val author = saveMember(organization, OrganizationRole.MEMBER)
        val seriesId = saveSeries(creator, organization)
        val firstPostId = savePost(author, organization.id)
        val privatePostId = savePost(author, organization.id, status = PostStatusEnum.PRIVATE)
        val lastPostId = savePost(creator, organization.id)
        listOf(firstPostId, privatePostId, lastPostId).forEach { seriesPostRepository.appendPost(seriesId, it) }
        seriesPostRepository.updateRanks(seriesId, mapOf(lastPostId to "0|a00000:", privatePostId to "0|a00008:"))

        // When & Then
        getSeriesDetail(seriesId, viewer = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.posts.id", contains(lastPostId.toString(), firstPostId.toString()))
            .body("data.postRanks.postId", contains(lastPostId.toString(), firstPostId.toString()))
            .body("data.postRanks.rank", contains("0|a00000:", "0|hzzzzz:"))
            .body("data.organization.id", equalTo(organization.id.toString()))
            .body("data.creatorId", equalTo(creator.id.toString()))
            .body("data.canEdit", equalTo(false))
            .body("data.canDelete", equalTo(false))
            .body("data.canEditPosts", equalTo(false))
        getSeriesDetail(seriesId, viewer = author)
            .body("data.posts.id", contains(lastPostId.toString(), privatePostId.toString(), firstPostId.toString()))
            .body("data.canEdit", equalTo(false))
            .body("data.canDelete", equalTo(false))
            .body("data.canEditPosts", equalTo(true))
        getSeriesDetail(seriesId, viewer = creator)
            .body("data.posts.id", contains(lastPostId.toString(), firstPostId.toString()))
            .body("data.canEdit", equalTo(true))
            .body("data.canDelete", equalTo(true))
    }

    @Test
    @DisplayName("보이는 글이 없는 시리즈 상세는 주인만 빈 목록으로 보고, 다른 사람과 없는 시리즈는 404를 받는다")
    fun getSeriesDetail_emptySeries_visibleToOwnerOnly() {
        // Given
        val owner = userRepository.saveTestUser()
        val visitor = userRepository.saveTestUser()
        val seriesId = saveSeries(owner, organization = null)
        seriesPostRepository.appendPost(seriesId, savePost(owner, status = PostStatusEnum.PRIVATE))

        // When & Then
        getSeriesDetail(seriesId, viewer = owner)
            .statusCode(HttpStatus.OK.value())
            .body("data.posts.status", contains(PostStatusEnum.PRIVATE.name))
            .body("data.organization", nullValue())
        listOf(visitor, null).forEach { viewer ->
            getSeriesDetail(seriesId, viewer)
                .statusCode(HttpStatus.NOT_FOUND.value())
                .body("status", equalTo(SeriesStatus.SERIES_NOT_FOUND.getCustomStatusCode()))
        }
        val emptySeriesId = saveSeries(owner, organization = null)
        getSeriesDetail(emptySeriesId, viewer = owner).body("data.posts", empty<Any>())
        getSeriesDetail(UUID.randomUUID(), viewer = owner).statusCode(HttpStatus.NOT_FOUND.value())
    }

    private fun saveMember(
        organization: Organization,
        role: OrganizationRole,
    ): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, user, role)
        return user
    }

    private fun saveSeries(
        creator: User,
        organization: Organization?,
    ): UUID =
        seriesRepository.save(
            Series(
                creator = creator,
                organizationId = organization?.id,
                title = "시리즈",
                description = null,
            ),
        ).id!!

    private fun savePost(
        author: User,
        organizationId: UUID? = null,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
    ): UUID = postRepository.save(Post(title = "글", content = "본문", author = author, status = status, organizationId = organizationId)).id!!

    private fun saveThumbnail(postId: UUID) {
        val thumbnail =
            attachmentRepository.saveTestAttachment(
                referenceId = postId,
                referenceType = AttachmentReferenceType.POST,
                objectKey = "posts/$postId/thumbnail.png",
                status = AttachmentStatus.CONFIRMED,
            )
        postRepository.updateThumbnailImage(postId, thumbnail.id)
    }

    private fun getUserSeries(
        userId: UUID,
        viewer: User?,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).`when`().get("/open-api/users/{userId}/series", userId).then()

    private fun getOrganizationSeries(
        organizationId: UUID,
        viewer: User?,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(viewer).`when`().get("/open-api/organizations/{organizationId}/series", organizationId).then()

    private fun getSeriesDetail(
        seriesId: UUID,
        viewer: User?,
    ): ValidatableResponse = jwtTokenProvider.requestAs(viewer).`when`().get("/open-api/series/{seriesId}", seriesId).then()

    companion object {
        private const val COVER_URL = "https://cdn.example.com/posts/thumbnail.png"
    }
}
