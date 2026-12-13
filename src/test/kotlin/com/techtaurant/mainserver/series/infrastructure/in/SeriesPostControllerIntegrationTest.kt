package com.techtaurant.mainserver.series.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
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
import com.techtaurant.mainserver.post.enums.PostStatus
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.series.entity.Series
import com.techtaurant.mainserver.series.enums.SeriesStatus
import com.techtaurant.mainserver.series.infrastructure.out.SeriesPostRepository
import com.techtaurant.mainserver.series.infrastructure.out.SeriesRepository
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@DisplayName("시리즈 글 추가·빼기·순서 변경 통합 테스트")
class SeriesPostControllerIntegrationTest : IntegrationTest() {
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
    private lateinit var postCoauthorRepository: PostCoauthorRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Test
    @DisplayName("주인은 개인 시리즈 맨 뒤에 보낸 순서대로 글을 담고, 이미 담긴 글과 겹친 ID는 건너뛴다")
    fun addSeriesPosts_personalSeries_appendsInRequestOrder() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = savePersonalSeries(owner)
        val (firstPostId, secondPostId, thirdPostId) = List(3) { savePost(owner) }
        seriesPostRepository.appendPost(seriesId, firstPostId)

        // When
        addPosts(owner, seriesId, listOf(thirdPostId, firstPostId, secondPostId, thirdPostId)).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(seriesPostRepository.findPostIdsBySeriesId(seriesId)).containsExactly(firstPostId, thirdPostId, secondPostId)
    }

    @Test
    @DisplayName("다른 조직 글·남의 글·개인 시리즈에 넣는 조직 글·비공개 글·없는 글을 보내면 거절하고 아무것도 담지 않는다")
    fun addSeriesPosts_notAllowedPost_rejectsWholeRequest() {
        // Given
        val organization = organizationRepository.saveTestOrganization("테크식당")
        val otherOrganization = organizationRepository.saveTestOrganization("다른식당")
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val otherMember = saveMember(organization, OrganizationRole.MEMBER)
        val organizationSeriesId = saveOrganizationSeries(organization, member)
        val personalSeriesId = savePersonalSeries(member)
        val organizationPostId = savePost(otherMember, organizationId = organization.id)
        val rejectedPostIdsBySeriesId =
            mapOf(
                organizationSeriesId to
                    listOf(
                        savePost(member, organizationId = otherOrganization.id),
                        savePost(member),
                        savePost(otherMember, organizationId = organization.id, status = PostStatusEnum.PRIVATE),
                    ),
                personalSeriesId to listOf(savePost(otherMember), savePost(member, organizationId = organization.id)),
            )

        // When & Then
        rejectedPostIdsBySeriesId.forEach { (seriesId, rejectedPostIds) ->
            rejectedPostIds.forEach { rejectedPostId ->
                addPosts(member, seriesId, listOf(organizationPostId, rejectedPostId))
                    .statusCode(HttpStatus.FORBIDDEN.value())
                    .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
            }
        }
        addPosts(member, organizationSeriesId, listOf(organizationPostId, UUID.randomUUID()))
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(PostStatus.POST_NOT_FOUND.getCustomStatusCode()))
        assertThat(seriesPostRepository.findPostIdsBySeriesId(organizationSeriesId)).isEmpty()
        assertThat(seriesPostRepository.findPostIdsBySeriesId(personalSeriesId)).isEmpty()

        // 만든 사람이 아닌 멤버의 조직 글도 조직 시리즈에는 담을 수 있다.
        addPosts(member, organizationSeriesId, listOf(organizationPostId)).statusCode(HttpStatus.OK.value())
        assertThat(seriesPostRepository.findPostIdsBySeriesId(organizationSeriesId)).containsExactly(organizationPostId)
    }

    @Test
    @DisplayName("조직 시리즈는 만든 사람이 아닌 멤버도 글을 다루고, 비멤버와 개인 시리즈의 다른 사용자는 403을 받는다")
    fun manageSeriesPosts_permission_memberOfOrganizationOrOwner() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val creator = saveMember(organization, OrganizationRole.MEMBER)
        val otherMember = saveMember(organization, OrganizationRole.MEMBER)
        val outsider = userRepository.saveTestUser()
        val organizationSeriesId = saveOrganizationSeries(organization, creator)
        val (firstPostId, secondPostId) = List(2) { savePost(creator, organizationId = organization.id) }
        val owner = userRepository.saveTestUser()
        val personalSeriesId = savePersonalSeries(owner)

        // When & Then
        addPosts(otherMember, organizationSeriesId, listOf(firstPostId, secondPostId)).statusCode(HttpStatus.OK.value())
        updatePostRanks(otherMember, organizationSeriesId, mapOf(secondPostId to "0|a00000:")).statusCode(HttpStatus.OK.value())
        removePost(otherMember, organizationSeriesId, firstPostId).statusCode(HttpStatus.NO_CONTENT.value())
        assertThat(seriesPostRepository.findPostIdsBySeriesId(organizationSeriesId)).containsExactly(secondPostId)
        assertThat(postRepository.existsById(firstPostId)).isTrue()

        addPosts(outsider, organizationSeriesId, listOf(firstPostId))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        getCandidatePosts(outsider, organizationSeriesId, keyword = null)
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(OrganizationStatus.ORGANIZATION_MEMBER_REQUIRED.getCustomStatusCode()))
        addPosts(outsider, personalSeriesId, listOf(savePost(outsider)))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.CANNOT_MODIFY_OTHERS_SERIES.getCustomStatusCode()))
        removePost(creator, organizationSeriesId, firstPostId)
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_FOUND.getCustomStatusCode()))
    }

    @Test
    @DisplayName("순서를 바꾼 글의 rank만 보내면 그 글만 옮겨지고, 보는 사람에게 보이지 않는 글은 제자리를 지킨다")
    fun updateSeriesPostRanks_movedPostOnly_keepsOtherPostsInPlace() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val (writer, mover) = List(2) { saveMember(organization, OrganizationRole.MEMBER) }
        val seriesId = saveOrganizationSeries(organization, writer)
        val firstPostId = savePost(writer, organizationId = organization.id)
        val hiddenPostId = savePost(writer, organizationId = organization.id, status = PostStatusEnum.PRIVATE)
        val thirdPostId = savePost(writer, organizationId = organization.id)
        listOf(firstPostId, hiddenPostId, thirdPostId).forEach { seriesPostRepository.appendPost(seriesId, it) }

        // When
        updatePostRanks(mover, seriesId, mapOf(thirdPostId to "0|hzzzzy:")).statusCode(HttpStatus.OK.value())

        // Then
        assertThat(seriesPostRepository.findPostIdsBySeriesId(seriesId)).containsExactly(thirdPostId, firstPostId, hiddenPostId)
    }

    @Test
    @DisplayName("다른 글과 같은 rank를 보내도 저장하고 글 ID 순으로 정렬한다")
    fun updateSeriesPostRanks_overlappingRank_sortsByPostId() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = savePersonalSeries(owner)
        val (firstPostId, secondPostId) = List(2) { savePost(owner) }
        val firstRank = seriesPostRepository.appendPost(seriesId, firstPostId)
        seriesPostRepository.appendPost(seriesId, secondPostId)

        // When
        updatePostRanks(owner, seriesId, mapOf(secondPostId to firstRank)).statusCode(HttpStatus.OK.value())

        // Then
        val expectedOrder = listOf(firstPostId, secondPostId).sortedBy { it.toString() }
        assertThat(seriesPostRepository.findPostIdsBySeriesId(seriesId)).containsExactlyElementsOf(expectedOrder)
    }

    @Test
    @DisplayName("시리즈에 없는 글이 섞이면 404, 같은 글을 두 번 보내면 400, rank 형식이 틀리면 400을 반환하고 아무것도 바꾸지 않는다")
    fun updateSeriesPostRanks_invalidRequest_changesNothing() {
        // Given
        val owner = userRepository.saveTestUser()
        val seriesId = savePersonalSeries(owner)
        val (firstPostId, secondPostId) = List(2) { savePost(owner) }
        listOf(firstPostId, secondPostId).forEach { seriesPostRepository.appendPost(seriesId, it) }
        val movedToFront = mapOf("postId" to secondPostId, "rank" to "0|a00000:")

        // When & Then
        requestUpdatePostRanks(owner, seriesId, listOf(movedToFront, mapOf("postId" to savePost(owner), "rank" to "0|a00000:")))
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_FOUND.getCustomStatusCode()))
        requestUpdatePostRanks(owner, seriesId, listOf(movedToFront, movedToFront))
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_RANK_DUPLICATED.getCustomStatusCode()))
        listOf("0|a00000", "0|a00000:0", "a00000").forEach { invalidRank ->
            requestUpdatePostRanks(owner, seriesId, listOf(mapOf("postId" to secondPostId, "rank" to invalidRank)))
                .statusCode(HttpStatus.BAD_REQUEST.value())
        }
        assertThat(seriesPostRepository.findPostIdsBySeriesId(seriesId)).containsExactly(firstPostId, secondPostId)
    }

    @Test
    @DisplayName("글 추가와 순서 변경이 동시에 와도 시리즈 잠금으로 차례로 처리해 둘 다 반영한다")
    fun addAndReorderSeriesPosts_concurrently_appliesBoth() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val (adder, reorderer) = List(2) { saveMember(organization, OrganizationRole.MEMBER) }
        val seriesId = saveOrganizationSeries(organization, adder)
        val (firstPostId, secondPostId) = List(2) { savePost(adder, organizationId = organization.id) }
        listOf(firstPostId, secondPostId).forEach { seriesPostRepository.appendPost(seriesId, it) }
        val addedPostIds = List(2) { savePost(reorderer, organizationId = organization.id) }
        val startLatch = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(3)

        // When
        val addStatusFutures =
            addedPostIds.map { postId ->
                executor.submit<Int> {
                    startLatch.await()
                    addPosts(adder, seriesId, listOf(postId)).extract().statusCode()
                }
            }
        val reorderStatusFuture =
            executor.submit<Int> {
                startLatch.await()
                updatePostRanks(reorderer, seriesId, mapOf(secondPostId to "0|a00000:")).extract().statusCode()
            }
        startLatch.countDown()
        val addStatusCodes = addStatusFutures.map { it.get(10, TimeUnit.SECONDS) }
        val reorderStatusCode = reorderStatusFuture.get(10, TimeUnit.SECONDS)
        executor.shutdown()

        // Then
        assertThat(addStatusCodes).containsOnly(HttpStatus.OK.value())
        assertThat(reorderStatusCode).isEqualTo(HttpStatus.OK.value())
        val savedPostIds = seriesPostRepository.findPostIdsBySeriesId(seriesId)
        assertThat(savedPostIds.take(2)).containsExactly(secondPostId, firstPostId)
        assertThat(savedPostIds.drop(2)).containsExactlyInAnyOrderElementsOf(addedPostIds)
    }

    @Test
    @DisplayName("후보 조회는 담을 수 있는 발행 글만 제목 검색어로 찾고, 이미 담겼는지와 다른 시리즈에 담긴 수를 알려 준다")
    fun getSeriesCandidatePosts_returnsAddablePostsWithSeriesState() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val member = saveMember(organization, OrganizationRole.MEMBER)
        val seriesId = saveOrganizationSeries(organization, member)
        val otherSeriesId = saveOrganizationSeries(organization, member)
        val containedPostId = savePost(member, organizationId = organization.id, title = "코틀린 100% 입문")
        val sharedPostId = savePost(member, organizationId = organization.id, title = "코틀린 코루틴")
        savePost(member, organizationId = organization.id, title = "자바 입문")
        savePost(member, organizationId = organization.id, title = "코틀린 비공개", status = PostStatusEnum.PRIVATE)
        savePost(member, title = "코틀린 개인 글")
        seriesPostRepository.appendPost(seriesId, containedPostId)
        listOf(containedPostId, sharedPostId).forEach { seriesPostRepository.appendPost(otherSeriesId, it) }

        // When & Then
        getCandidatePosts(member, seriesId, keyword = "코틀린")
            .statusCode(HttpStatus.OK.value())
            .body("data.postId", contains(sharedPostId.toString(), containedPostId.toString()))
            .body("data.alreadyInSeries", contains(false, true))
            .body("data.otherSeriesCount", contains(1, 1))
            .body("data[0].authorName", equalTo(member.name))
        getCandidatePosts(member, seriesId, keyword = "100%")
            .body("data.postId", contains(containedPostId.toString()))
    }

    @Test
    @DisplayName("개인 시리즈에는 주인이 공동 저자로 참여한 개인 글을 담고 후보로 보여 주지만, 공동 저자로 참여한 조직 글은 담지 않는다")
    fun addSeriesPosts_personalSeries_containsCoauthoredPersonalPost() {
        // Given
        val organization = organizationRepository.saveTestOrganization()
        val owner = saveMember(organization, OrganizationRole.MEMBER)
        val author = saveMember(organization, OrganizationRole.MEMBER)
        val seriesId = savePersonalSeries(owner)
        val coauthoredPostId = savePost(author, title = "공동 저자 글")
        val coauthoredOrganizationPostId = savePost(author, organizationId = organization.id, title = "공동 저자 조직 글")
        savePost(author, title = "남의 글")
        listOf(coauthoredPostId, coauthoredOrganizationPostId).forEach { postCoauthorRepository.saveCoauthors(it, listOf(owner.id!!)) }

        // When & Then
        getCandidatePosts(owner, seriesId, keyword = null)
            .statusCode(HttpStatus.OK.value())
            .body("data.postId", contains(coauthoredPostId.toString()))
        addPosts(owner, seriesId, listOf(coauthoredOrganizationPostId))
            .statusCode(HttpStatus.FORBIDDEN.value())
            .body("status", equalTo(SeriesStatus.SERIES_POST_NOT_ALLOWED.getCustomStatusCode()))
        addPosts(owner, seriesId, listOf(coauthoredPostId)).statusCode(HttpStatus.OK.value())
        assertThat(seriesPostRepository.findPostIdsBySeriesId(seriesId)).containsExactly(coauthoredPostId)
    }

    private fun saveMember(
        organization: Organization,
        role: OrganizationRole,
    ): User {
        val user = userRepository.saveTestUser()
        organizationMemberRepository.saveTestMember(organization, user, role)
        return user
    }

    private fun savePersonalSeries(owner: User): UUID =
        seriesRepository.save(Series(ownerUser = owner, ownerOrganization = null, creator = owner, title = "시리즈", description = null)).id!!

    private fun saveOrganizationSeries(
        organization: Organization,
        creator: User,
    ): UUID =
        seriesRepository.save(
            Series(ownerUser = null, ownerOrganization = organization, creator = creator, title = "시리즈", description = null),
        ).id!!

    private fun savePost(
        author: User,
        organizationId: UUID? = null,
        title: String = "글",
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
    ): UUID =
        postRepository.save(Post(title = title, content = "본문", author = author, status = status, organizationId = organizationId)).id!!

    private fun addPosts(
        requester: User,
        seriesId: UUID,
        postIds: List<UUID>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(mapOf("postIds" to postIds))
            .`when`()
            .post("/api/series/{seriesId}/posts", seriesId)
            .then()

    private fun removePost(
        requester: User,
        seriesId: UUID,
        postId: UUID,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .`when`()
            .delete("/api/series/{seriesId}/posts/{postId}", seriesId, postId)
            .then()

    private fun updatePostRanks(
        requester: User,
        seriesId: UUID,
        rankByPostId: Map<UUID, String>,
    ): ValidatableResponse =
        requestUpdatePostRanks(
            requester,
            seriesId,
            rankByPostId.map {
                    (postId, rank) ->
                mapOf("postId" to postId, "rank" to rank)
            },
        )

    private fun requestUpdatePostRanks(
        requester: User,
        seriesId: UUID,
        postRanks: List<Map<String, Any>>,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .contentType(ContentType.JSON)
            .body(mapOf("postRanks" to postRanks))
            .`when`()
            .patch("/api/series/{seriesId}/posts/rank", seriesId)
            .then()

    private fun getCandidatePosts(
        requester: User,
        seriesId: UUID,
        keyword: String?,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(requester)
            .apply { keyword?.let { queryParam("keyword", it) } }
            .`when`()
            .get("/api/series/{seriesId}/candidate-posts", seriesId)
            .then()
}
