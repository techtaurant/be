package com.techtaurant.mainserver.search.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.base.SqlStatementCounter
import com.techtaurant.mainserver.common.enums.LikeStatus
import com.techtaurant.mainserver.message.application.MessageLikeLogService
import com.techtaurant.mainserver.message.application.MessageReplyWriteService
import com.techtaurant.mainserver.message.dto.CreateMessageReplyRequest
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("메시지 검색 통합 테스트")
class SearchMessageIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var messageRepository: MessageRepository

    @Autowired
    private lateinit var messageReplyWriteService: MessageReplyWriteService

    @Autowired
    private lateinit var messageLikeLogService: MessageLikeLogService

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var userBanRepository: UserBanRepository

    @Autowired
    private lateinit var postRepository: PostRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var sqlStatementCounter: SqlStatementCounter

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["체크포인트", "쓰기", "복구"])
    @DisplayName("본문, 이어 쓴 문단, 답글의 답글 중 한 곳에만 검색어가 있어도 맨 위 메시지 하나가 나온다")
    fun getSearchMessages_keywordInOnePart_returnsRootMessage(keyword: String) {
        // Given
        val root = saveMessage("체크포인트 간격", continuedContents = listOf("쓰기 부하가 줄었다"))
        val reply = saveReply(root, "대신 어떤 점이 달라졌나요?")
        saveReply(reply, "복구가 늦어졌어요")
        saveMessage("백업 주기")

        // When
        val response = searchMessages(keyword)

        // Then
        response
            .body("data.content.id", contains(root.toString()))
            .body("data.content[0].content", equalTo("체크포인트 간격"))
            .body("data.content[0].replyCount", equalTo(2))
    }

    @Test
    @DisplayName("줄 댓글이 인용한 줄에만 검색어가 있으면 그 줄 댓글이 나온다")
    fun getSearchMessages_keywordOnlyInQuotedLine_returnsLineComment() {
        // Given
        val post = postRepository.save(Post("운영 기록", "버퍼를 비운다", userRepository.saveTestUser()))
        val line = saveLineComment(post, "주의가 필요해요")
        saveMessage("주의가 필요해요")

        // When
        val response = searchMessages("버퍼")

        // Then
        response.body("data.content.id", contains(line.toString())).body("data.content[0].kind", equalTo("LINE"))
    }

    @Test
    @DisplayName("본문과 답글 두 개가 모두 맞아도 목록과 전체 탭에서 대화를 한 번만 센다")
    fun getSearchMessages_rootAndTwoRepliesMatch_returnsOneConversation() {
        // Given
        val root = saveMessage("백업 주기")
        saveReply(root, "매일 백업해요")
        saveReply(root, "증분 백업도 해요")

        // When
        val summary = searchSummary("백업")
        val messages = searchMessages("백업")

        // Then
        messages.body("data.content.id", contains(root.toString()))
        summary
            .body("data.messages.content.id", contains(root.toString()))
            .body("data.messages.totalCount", equalTo(1))
            .body("data.bestMatchType", equalTo("MESSAGE"))
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["점검", "압축", "복원"])
    @DisplayName("지운 맨 위 메시지, 지운 답글과 그 아래 함께 지운 답글은 목록과 전체 수에서 빠진다")
    fun getSearchMessages_deletedMessageOrReply_excludesFromListAndTotalCount(keyword: String) {
        // Given
        val deletedRoot = saveMessage("점검 시간")
        val root = saveMessage("백업 주기")
        val reply = saveReply(root, "압축 방법")
        val nested = saveReply(reply, "복원 순서")
        jdbcTemplate.update("UPDATE messages SET deleted_at_utc = now() WHERE id IN (?, ?, ?)", deletedRoot, reply, nested)

        // When
        val messages = searchMessages(keyword)
        val summary = searchSummary(keyword)

        // Then
        assertNoMessages(messages, summary)
    }

    @Test
    @DisplayName("글을 비공개로 바꾸면 글쓴이와 비로그인 사용자 모두 줄 댓글과 글의 대화를 찾을 수 없다")
    fun getSearchMessages_postMadePrivate_excludesLineCommentEvenForPostAuthor() {
        // Given
        val author = userRepository.saveTestUser()
        val post = postRepository.save(Post("운영 기록", "버퍼를 비운다", author))
        val representative = Message(MessageKind.POST, author.id!!, "글을 발행했어요", postId = post.id, searchText = "")
        val root = messageRepository.saveRootMessage(representative, emptyList()).id!!
        saveReply(root, "잠금 범위가 궁금해요")
        val line = saveLineComment(post, "잠금을 확인하세요")

        // When
        postRepository.save(post.apply { status = PostStatusEnum.PRIVATE })
        val messages = searchMessages("잠금", author)
        val summary = searchSummary("잠금", author)

        // Then
        assertNoMessages(messages, summary)
        assertNoMessages(searchMessages("잠금"), searchSummary("잠금"))
        postRepository.save(post.apply { status = PostStatusEnum.PUBLISHED })
        searchMessages("잠금", author).body("data.content.id", contains(line.toString(), root.toString()))
    }

    @Test
    @DisplayName("차단한 사람이 쓴 답글에서만 맞는 대화와 그 사람의 대화 및 글에 달린 줄 댓글은 로그인하지 않았을 때만 나온다")
    fun getSearchMessages_bannedReplyOrRootAuthor_excludesOnlyForViewer() {
        // Given
        val viewer = userRepository.saveTestUser()
        val banned = userRepository.saveTestUser()
        val rootWithBannedReply = saveMessage("보관 기간")
        val bannedRoot = saveMessage("저장 위치", banned)
        val post = postRepository.save(Post("운영 기록", "버퍼를 비운다", banned))
        val line = saveLineComment(post, "백업 시점")
        saveReply(bannedRoot, "원격 백업")
        saveReply(rootWithBannedReply, "매일 백업", banned)
        userBanRepository.save(UserBan(user = viewer, bannedUser = banned))

        // When
        val anonymous = searchMessages("백업")
        val messages = searchMessages("백업", viewer)
        val summary = searchSummary("백업", viewer)

        // Then
        val expectedIds = listOf(line, bannedRoot, rootWithBannedReply).map { it.toString() }
        anonymous.body("data.content.id", equalTo(expectedIds))
        searchSummary("백업")
            .body("data.messages.content.id", equalTo(expectedIds))
            .body("data.messages.totalCount", equalTo(3))
        assertNoMessages(messages, summary)
    }

    @Test
    @DisplayName("내가 추천한 메시지를 찾으면 추천 상태가 LIKE이고 로그인하지 않으면 NONE이다")
    fun getSearchMessages_likedMessage_returnsViewerLikeStatus() {
        // Given
        val viewer = userRepository.saveTestUser()
        val root = saveMessage("백업 안내")
        messageLikeLogService.recordLike(root, viewer.id!!, LikeStatus.LIKE)

        // When
        val messages = searchMessages("백업", viewer)
        val anonymous = searchMessages("백업")

        // Then
        messages.body("data.content.likeStatus", contains("LIKE"))
        anonymous.body("data.content.likeStatus", contains("NONE"))
    }

    @Test
    @DisplayName("한 글자로 찾으면 본문에 그 글자가 있어도 목록과 전체 탭에 메시지가 없다")
    fun getSearchMessages_singleCharacter_returnsNoMessages() {
        // Given
        saveMessage("방 관리")

        // When
        val messages = searchMessages("방")
        val summary = searchSummary("방")

        // Then
        assertNoMessages(messages, summary)
    }

    @Test
    @DisplayName("전체 탭에서 이름이 검색어로 시작하는 조직은 본문이 맞는 메시지보다 잘 맞는 결과다")
    fun getSearchSummary_messageAndOrganizationNamePrefix_returnsOrganizationAsBestMatch() {
        // Given
        val root = saveMessage("백업")
        val organization = organizationRepository.save(Organization("백업 연구회", description = null, logoAttachmentId = null))

        // When
        val summary = searchSummary("백업")

        // Then
        summary
            .body("data.messages.totalCount", equalTo(1))
            .body("data.messages.content.id", contains(root.toString()))
            .body("data.organizations.content.id", contains(organization.id.toString()))
            .body("data.bestMatchType", equalTo("ORGANIZATION"))
    }

    @Test
    @DisplayName("같은 시각에 올린 두 대화를 한 개씩 이어 찾으면 답글에서만 맞은 대화도 한 번씩 나오고 두 번째 쪽에서 끝난다")
    fun getSearchMessages_sameCreatedAtWithCursor_returnsEachConversationOnce() {
        // Given
        val byReply = saveMessage("보관 기간")
        val byContent = saveMessage("백업 주기")
        jdbcTemplate.update("UPDATE messages SET created_at_utc = now() WHERE id IN (?, ?)", byReply, byContent)
        saveReply(byReply, "매일 백업해요")
        val expectedIds = listOf(byReply.toString(), byContent.toString()).sortedDescending()
        val path = "/open-api/search/messages"

        fun pageRequest() = jwtTokenProvider.requestAs(null).queryParam("keyword", "백업").queryParam("size", 1)

        // When
        val first = pageRequest().`when`().get(path).then().statusCode(HttpStatus.OK.value())
        val cursor = first.extract().jsonPath().getString("data.nextCursor")
        assertThat(cursor).isNotBlank()
        val second = pageRequest().queryParam("cursor", cursor).`when`().get(path).then().statusCode(HttpStatus.OK.value())

        // Then
        first.body("data.content.id", contains(expectedIds.first())).body("data.hasNext", equalTo(true))
        second.body("data.content.id", contains(expectedIds.last())).body("data.hasNext", equalTo(false))
        assertThat(second.extract().jsonPath().getMap<String, Any?>("data")).containsEntry("nextCursor", null)
    }

    @Test
    @DisplayName("검색어에 맞는 대화가 20개여도 1개일 때와 같은 횟수로 DB를 조회한다")
    fun getSearchMessages_twentyMatchingMessages_keepsStatementCount() {
        // Given
        val viewer = userRepository.saveTestUser()
        saveMessage("쿼리")
        repeat(20) { saveMessage("백업 $it") }

        // When
        val one = sqlStatementCounter.countStatements { searchMessages("쿼리", viewer).body("data.content", hasSize<Any>(1)) }
        val twenty = sqlStatementCounter.countStatements { searchMessages("백업", viewer).body("data.content", hasSize<Any>(20)) }

        // Then
        assertThat(one).isPositive()
        assertThat(twenty).isEqualTo(one)
    }

    private fun saveMessage(
        content: String,
        author: User = userRepository.saveTestUser(),
        continuedContents: List<String> = emptyList(),
    ): UUID = messageRepository.saveRootMessage(Message(MessageKind.MESSAGE, author.id!!, content, continuedContents), emptyList()).id!!

    private fun saveLineComment(
        post: Post,
        content: String,
    ): UUID {
        val author = userRepository.saveTestUser()
        val line = Message(MessageKind.LINE, author.id!!, content, postId = post.id, searchText = "$content\n${post.content}")
        return messageRepository.saveRootMessage(line, emptyList()).id!!
    }

    private fun saveReply(
        parentId: UUID,
        content: String,
        author: User = userRepository.saveTestUser(),
    ): UUID = messageReplyWriteService.createReply(author.id!!, parentId, CreateMessageReplyRequest(content)).id

    private fun assertNoMessages(
        messages: ValidatableResponse,
        summary: ValidatableResponse,
    ) {
        messages.body("data.content", hasSize<Any>(0))
        summary.body("data.messages.content", hasSize<Any>(0)).body("data.messages.totalCount", equalTo(0))
    }

    private fun searchMessages(
        keyword: String,
        viewer: User? = null,
    ): ValidatableResponse = search("/open-api/search/messages", keyword, viewer)

    private fun searchSummary(
        keyword: String,
        viewer: User? = null,
    ): ValidatableResponse = search("/open-api/search", keyword, viewer)

    private fun search(
        path: String,
        keyword: String,
        viewer: User?,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(viewer).queryParam("keyword", keyword).`when`().get(path).then().statusCode(HttpStatus.OK.value())
}
