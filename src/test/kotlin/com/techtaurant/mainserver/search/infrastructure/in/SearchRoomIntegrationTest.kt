package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.realtime.application.RealtimeConnectionKey
import com.techtaurant.mainserver.realtime.application.RoomOnlineCounter
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("방 검색 통합 테스트")
class SearchRoomIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var roomOnlineCounter: RoomOnlineCounter

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Test
    @DisplayName("소개에만 검색어가 있는 방을 찾으면 소개가 발췌문으로 나온다")
    fun getSearchRooms_keywordOnlyInDescription_returnsRoomWithExcerpt() {
        // Given
        val room = tagRepository.saveTestRoom("데이터베이스")
        roomMemberRepository.saveTestRoomMember(room, userRepository.saveTestUser())
        val description = "운영, 튜닝, 버전 소식을 나누는 방"
        jdbcTemplate.update("UPDATE tags SET description = ? WHERE id = ?", description, room.id)

        // When
        val response = searchRooms("튜닝")

        // Then
        response
            .body("data.content.id", contains(room.id.toString()))
            .body("data.content[0].excerpt", equalTo(mapOf("text" to description, "isCutAtStart" to false, "isCutAtEnd" to false)))
    }

    @Test
    @DisplayName("링크에만 붙은 방도 이름으로 찾을 수 있다")
    fun getSearchRooms_roomWithOnlyLink_returnsRoomByName() {
        // Given
        val room = tagRepository.saveTestRoom("Kotlin")
        linkRepository.save(Link(title = "링크", url = "https://example.com/link", summary = "요약", tags = mutableSetOf(room)))

        // When
        val response = searchRooms("Kotlin")

        // Then
        response
            .body("data.content.id", contains(room.id.toString()))
            .body("data.content.name", contains(room.name))
            .body("data.content.memberCount", contains(0))
    }

    @Test
    @DisplayName("다른 사람의 초안에만 붙은 태그는 방 검색 목록과 전체 탭의 결과 및 개수에서 빠진다")
    fun getSearchRooms_tagOnDraftOnly_excludesFromListAndTotalCount() {
        // Given
        val author = userRepository.saveTestUser()
        val draftTag = tagRepository.saveTestRoom("백업")
        val draft = Post(title = "초안", content = "본문", author = author, tags = mutableSetOf(draftTag), status = PostStatusEnum.DRAFT)
        postRepository.save(draft)
        val visibleRoom = tagRepository.saveTestRoom("백업과 복구")
        roomMemberRepository.saveTestRoomMember(visibleRoom, author)

        // When
        val summary = searchSummary("백업")
        val rooms = searchRooms("백업")

        // Then
        rooms.body("data.content.id", contains(visibleRoom.id.toString()))
        summary
            .body("data.rooms.content.id", contains(visibleRoom.id.toString()))
            .body("data.rooms.totalCount", equalTo(1))
    }

    @Test
    @DisplayName("참여자 세 명 중 한 명이 방을 보고 있으면 참여자 수는 3이고 지금 대화 중인 사람 수는 1이다")
    fun getSearchRooms_threeMembersOneOnline_returnsBothCounts() {
        // Given
        val room = tagRepository.saveTestRoom("Spring")
        val members = List(3) { userRepository.saveTestUser() }
        members.forEach { roomMemberRepository.saveTestRoomMember(room, it) }
        val connection = RealtimeConnectionKey(requireNotNull(members.first().id), UUID.randomUUID())
        roomOnlineCounter.openConnection(connection, room.id)

        // When
        val response =
            try {
                searchRooms("Spring")
            } finally {
                roomOnlineCounter.openConnection(connection, null)
            }

        // Then
        response
            .body("data.content.id", contains(room.id.toString()))
            .body("data.content.memberCount", contains(3))
            .body("data.content.onlineCount", contains(1))
    }

    @Test
    @DisplayName("전체 탭에서 이름이 검색어와 같은 방이 제목이 검색어로 시작하는 글보다 잘 맞는 결과다")
    fun getSearchSummary_exactRoomNameAndPostTitlePrefix_returnsRoomAsBestMatch() {
        // Given
        val author = userRepository.saveTestUser()
        val room = tagRepository.saveTestRoom("PostgreSQL")
        roomMemberRepository.saveTestRoomMember(room, author)
        val post = postRepository.save(Post(title = "PostgreSQL 18 새 기능", content = "본문", author = author))

        // When
        val response = searchSummary("postgresql")

        // Then
        response
            .body("data.posts.content.id", contains(post.id.toString()))
            .body("data.bestMatchType", equalTo("ROOM"))
            .body("data.rooms.content.id", contains(room.id.toString()))
            .body("data.rooms.totalCount", equalTo(1))
    }

    @Test
    @DisplayName("검색어에 맞는 방이 20개여도 1개일 때와 같은 횟수로 DB를 조회한다")
    fun getSearchRooms_twentyMatchingRooms_keepsStatementCount() {
        // Given
        val member = userRepository.saveTestUser()
        roomMemberRepository.saveTestRoomMember(tagRepository.saveTestRoom("쿼리"), member)
        repeat(20) { roomMemberRepository.saveTestRoomMember(tagRepository.saveTestRoom("백업 $it"), member) }

        // When
        val oneRoomStatementCount = sqlStatementCounter.countStatements { searchRooms("쿼리").body("data.content", hasSize<Any>(1)) }
        val twentyRoomsStatementCount = sqlStatementCounter.countStatements { searchRooms("백업").body("data.content", hasSize<Any>(20)) }

        // Then
        assertThat(oneRoomStatementCount).isPositive()
        assertThat(twentyRoomsStatementCount).isEqualTo(oneRoomStatementCount)
    }

    private fun searchRooms(keyword: String): ValidatableResponse = search("/open-api/search/rooms", keyword)

    private fun searchSummary(keyword: String): ValidatableResponse = search("/open-api/search", keyword)

    private fun search(
        path: String,
        keyword: String,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(null).queryParam("keyword", keyword).`when`().get(path).then().statusCode(HttpStatus.OK.value())
}
