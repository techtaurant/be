package com.techtaurant.mainserver.room.infrastructure.`in`

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.status.DefaultStatus
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.infrastructure.out.RoomMemberRepository
import com.techtaurant.mainserver.room.saveTestLeftRoomMember
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.room.saveTestRoomMember
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.path.json.JsonPath
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsInAnyOrder
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.Base64
import java.util.UUID

private const val ROOM_NOT_FOUND_STATUS = 12001

@DisplayName("방 목록과 방 상세 조회 통합 테스트")
class RoomReadIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var roomMemberRepository: RoomMemberRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var linkRepository: LinkRepository

    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    private val author by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("접속한 사람이 없으면 방 목록은 참여자가 많은 순서이고, 참여자 수가 같으면 id 순서다")
    fun getRooms_differentMemberCounts_returnsMostMembersFirst() {
        // Given
        val emptyRoom = saveRoomWithMembers("나간 사람만 있는 방", memberCount = 0, roomId = roomIdOf(1))
        savePost(emptyRoom, PostStatusEnum.PUBLISHED)
        roomMemberRepository.saveTestLeftRoomMember(emptyRoom, author)
        saveRoomWithMembers("한 명인 방 둘째", memberCount = 1, roomId = roomIdOf(3))
        saveRoomWithMembers("한 명인 방 첫째", memberCount = 1, roomId = roomIdOf(2))
        saveRoomWithMembers("세 명인 방", memberCount = 3, roomId = roomIdOf(4))

        // When & Then
        getRooms()
            .body("data.content.name", contains("세 명인 방", "한 명인 방 첫째", "한 명인 방 둘째", "나간 사람만 있는 방"))
            .body("data.content.memberCount", contains(3, 1, 1, 0))
            .body("data.hasNext", equalTo(false))
            .body("data.nextCursor", nullValue())
            .body("data.size", equalTo(4))
    }

    @Test
    @DisplayName("두 개씩 끝까지 이어 읽으면 빠지거나 겹치는 방이 없다")
    fun getRooms_readToLastPage_returnsEveryRoomOnce() {
        // Given
        val roomIdsInOrder =
            listOf(2, 1, 1, 1, 0).mapIndexed { index, memberCount ->
                val room = saveRoomWithMembers("방 $index", memberCount, roomId = roomIdOf(index + 1))
                savePost(room, PostStatusEnum.PUBLISHED)
                room.id.toString()
            }

        // When
        val pages = mutableListOf<JsonPath>()
        do {
            pages += getRooms(cursor = pages.lastOrNull()?.getString("data.nextCursor"), size = 2).extract().jsonPath()
        } while (pages.last().getBoolean("data.hasNext") && pages.size < roomIdsInOrder.size)

        // Then
        val roomIdsByPage = pages.map { it.getList<String>("data.content.id") }
        assertThat(roomIdsByPage).isEqualTo(roomIdsInOrder.chunked(2))
        assertThat(pages.last().getString("data.nextCursor")).isNull()
    }

    @ParameterizedTest
    @ValueSource(strings = ["kot", " #KOT "])
    @DisplayName("이름의 일부를 대소문자나 앞의 #, 앞뒤 공백이 다르게 적어도 같은 방을 찾는다")
    fun getRooms_partOfNameInDifferentForms_returnsMatchingRoom(keyword: String) {
        // Given
        listOf("Kotlin", "Spring").forEach { saveRoomWithMembers(it, memberCount = 1) }

        // When & Then
        getRooms(keyword).body("data.content.name", contains("Kotlin"))
    }

    @Test
    @DisplayName("%로 찾으면 이름에 %가 있는 방만 나온다")
    fun getRooms_percentKeyword_returnsOnlyRoomsContainingPercent() {
        // Given
        listOf("Kotlin", "커버리지 100% 달성").forEach { saveRoomWithMembers(it, memberCount = 1) }

        // When & Then
        getRooms(keyword = "%").body("data.content.name", contains("커버리지 100% 달성"))
    }

    @Test
    @DisplayName("#만 보내면 거르지 않은 목록이 나온다")
    fun getRooms_onlyHashKeyword_returnsUnfilteredRooms() {
        // Given
        listOf("Kotlin", "Spring").forEach { saveRoomWithMembers(it, memberCount = 1) }

        // When & Then
        getRooms(keyword = "#").body("data.content.name", containsInAnyOrder("Kotlin", "Spring"))
    }

    @Test
    @DisplayName("초안이나 비공개 글에만 붙은 태그는 방 목록에 없고, 링크에만 붙었거나 참여자만 있는 태그는 있다")
    fun getRooms_roomsWithoutPublishedPost_returnsOnlyRoomsWithLinkOrMember() {
        // Given
        savePost(tagRepository.saveTestRoom("초안만 있는 방"), PostStatusEnum.DRAFT)
        savePost(tagRepository.saveTestRoom("비공개 글만 있는 방"), PostStatusEnum.PRIVATE)
        saveLink(tagRepository.saveTestRoom("링크만 있는 방"))
        saveRoomWithMembers("참여자만 있는 방", memberCount = 1)

        // When & Then
        getRooms().body("data.content.name", containsInAnyOrder("링크만 있는 방", "참여자만 있는 방"))
    }

    @Test
    @DisplayName("글, 링크, 참여자 없이 메시지만 있는 방은 목록에 있고, 메시지를 지우거나 비공개 글의 메시지만 남으면 없다")
    fun getRooms_roomWithOnlyMessage_returnsRoomWhileMessageIsVisible() {
        // Given
        val message = Message(MessageKind.MESSAGE, author.id!!, "메시지")
        messageRepository.saveRootMessage(message, listOf(tagRepository.saveTestRoom("메시지만 있는 방").id!!))
        val privatePost = postRepository.save(Post(title = "글", content = "본문", author = author, status = PostStatusEnum.PRIVATE))
        val hiddenMessage = Message(MessageKind.POST, author.id!!, "비공개 글의 메시지", postId = privatePost.id)
        messageRepository.saveRootMessage(hiddenMessage, listOf(tagRepository.saveTestRoom("비공개 글의 메시지만 있는 방").id!!))

        // When & Then
        getRooms().body("data.content.name", contains("메시지만 있는 방"))
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id = ?", message.id)
        getRooms().body("data.content", empty<Any>())
    }

    @ParameterizedTest
    @ValueSource(strings = ["not-a-cursor", "3_not-a-room-id"])
    @DisplayName("읽을 수 없는 커서를 보내면 오류 없이 빈 페이지를 받는다")
    fun getRooms_unreadableCursor_returnsEmptyPage(cursor: String) {
        // Given
        saveRoomWithMembers("Kotlin", memberCount = 1)

        // When & Then
        getRooms(cursor = cursor)
            .body("data.content", empty<Any>())
            .body("data.nextCursor", nullValue())
            .body("data.hasNext", equalTo(false))
            .body("data.size", equalTo(0))
    }

    @Test
    @DisplayName("접속 인원이 없는 예전 모양의 커서를 보내면 오류 없이 빈 페이지를 받는다")
    fun getRooms_cursorWithoutOnlineCount_returnsEmptyPage() {
        // Given
        val crowdedRoom = saveRoomWithMembers("Kotlin", memberCount = 2)
        saveRoomWithMembers("Spring", memberCount = 1)
        val previousCursor = Base64.getUrlEncoder().withoutPadding().encodeToString("2|${crowdedRoom.id}".toByteArray())

        // When & Then
        getRooms(cursor = previousCursor)
            .body("data.content", empty<Any>())
            .body("data.nextCursor", nullValue())
            .body("data.hasNext", equalTo(false))
            .body("data.size", equalTo(0))
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 101])
    @DisplayName("한 번에 볼 방의 수가 1~100을 벗어나면 400을 받는다")
    fun getRooms_sizeOutOfRange_returnsBadRequest(size: Int) {
        given()
            .queryParam("size", size)
            .get("/open-api/rooms")
            .then()
            .statusCode(HttpStatus.BAD_REQUEST.value())
            .body("status", equalTo(DefaultStatus.BAD_REQUEST.getCustomStatusCode()))
    }

    @Test
    @DisplayName("방이 1개에서 20개로 늘어도 목록을 조회하는 SQL 수는 그대로다")
    fun getRooms_moreRooms_keepsSqlStatementCount() {
        // Given
        saveRoomWithMembers("방 1", memberCount = 1)

        // When
        val singleRoomStatementCount = countStatementsOfGetRooms(expectedRoomCount = 1)
        (2..20).forEach { saveRoomWithMembers("방 $it", memberCount = 1) }
        val manyRoomsStatementCount = countStatementsOfGetRooms(expectedRoomCount = 20)

        // Then
        assertThat(manyRoomsStatementCount).isPositive().isEqualTo(singleRoomStatementCount)
    }

    @Test
    @DisplayName("로그인하지 않아도 방의 이름과 소개, 나간 사람을 뺀 참여자 수를 본다")
    fun getRoom_anonymous_returnsRoomWithoutCountingLeftMembers() {
        // Given
        val room = saveRoomWithMembers("Kotlin", memberCount = 2)
        roomMemberRepository.saveTestLeftRoomMember(room, author)
        jdbcTemplate.update("UPDATE tags SET description = ? WHERE id = ?", "코틀린을 이야기하는 방", room.id)

        // When & Then
        getRoom(requireNotNull(room.id))
            .statusCode(HttpStatus.OK.value())
            .body("data.id", equalTo(room.id.toString()))
            .body("data.name", equalTo("Kotlin"))
            .body("data.description", equalTo("코틀린을 이야기하는 방"))
            .body("data.memberCount", equalTo(2))
    }

    @Test
    @DisplayName("초안에만 붙어 목록에 나오지 않는 방도 상세는 볼 수 있다")
    fun getRoom_roomHiddenFromList_returnsRoom() {
        // Given
        val room = tagRepository.saveTestRoom("초안만 있는 방")
        savePost(room, PostStatusEnum.DRAFT)

        // When & Then
        getRoom(requireNotNull(room.id))
            .statusCode(HttpStatus.OK.value())
            .body("data.name", equalTo("초안만 있는 방"))
            .body("data.description", nullValue())
            .body("data.memberCount", equalTo(0))
    }

    @Test
    @DisplayName("없는 방의 상세를 조회하면 방을 찾을 수 없다는 404를 받는다")
    fun getRoom_unknownRoom_returnsRoomNotFound() {
        getRoom(UUID.randomUUID())
            .statusCode(HttpStatus.NOT_FOUND.value())
            .body("status", equalTo(ROOM_NOT_FOUND_STATUS))
    }

    @Test
    @DisplayName("방 상세 API 문서의 404 예시에 방을 찾을 수 없다는 오류가 있다")
    fun apiDocs_getRoom_documentsRoomNotFound() {
        // When
        val apiDocs = given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value()).extract().asString()

        // Then
        val notFoundExamples =
            jacksonObjectMapper().readTree(apiDocs)
                .path("paths").path("/open-api/rooms/{roomId}").path("get")
                .path("responses").path("404")
                .path("content").path("application/json").path("examples")
        assertThat(notFoundExamples.map { it.path("value").path("status").asInt() }).contains(ROOM_NOT_FOUND_STATUS)
    }

    private fun getRooms(
        keyword: String? = null,
        cursor: String? = null,
        size: Int? = null,
    ): ValidatableResponse =
        given()
            .queryParams(
                listOfNotNull(keyword?.let { "keyword" to it }, cursor?.let { "cursor" to it }, size?.let { "size" to it }).toMap(),
            )
            .get("/open-api/rooms")
            .then()
            .statusCode(HttpStatus.OK.value())

    private fun countStatementsOfGetRooms(expectedRoomCount: Int): Int =
        sqlStatementCounter.countStatements { getRooms().body("data.content.size()", equalTo(expectedRoomCount)) }

    private fun getRoom(roomId: UUID): ValidatableResponse = given().get("/open-api/rooms/{roomId}", roomId).then()

    private fun roomIdOf(order: Int): UUID = UUID.fromString("00000000-0000-7000-8000-00000000000$order")

    private fun saveRoomWithMembers(
        name: String,
        memberCount: Int,
        roomId: UUID? = null,
    ): Tag {
        val room = tagRepository.saveTestRoom(name, roomId)
        repeat(memberCount) { roomMemberRepository.saveTestRoomMember(room, userRepository.saveTestUser()) }
        return room
    }

    private fun savePost(
        room: Tag,
        status: PostStatusEnum,
    ) {
        postRepository.save(Post(title = "글", content = "본문", author = author, tags = mutableSetOf(room), status = status))
    }

    private fun saveLink(room: Tag) {
        linkRepository.save(Link(title = "링크", url = "https://example.com/link", summary = "요약", tags = mutableSetOf(room)))
    }
}
