package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.link.application.LinkCrawlLinkCollector
import com.techtaurant.mainserver.link.entity.LinkCrawlBatch
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.dto.CreatePostRequest
import com.techtaurant.mainserver.post.entity.Tag
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

private const val TAG_COUNT_EXCEEDED_STATUS = 2010
private const val TAG_NAME_TOO_LONG_STATUS = 2015

@DisplayName("태그 이름 규칙과 방을 연 사람의 참여 통합 테스트")
class TagResolutionIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var tagWriteService: TagWriteService

    @Autowired
    private lateinit var postWriteService: PostWriteService

    @Autowired
    private lateinit var linkCrawlLinkCollector: LinkCrawlLinkCollector

    @Autowired
    private lateinit var tagRepository: TagRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val author by lazy { userRepository.saveTestUser() }

    @Test
    @DisplayName("대소문자만 다른 태그가 이미 있으면 그 태그로 이어지고 처음 표기를 보인다")
    fun createPost_tagDiffersOnlyInCase_usesExistingTag() {
        // Given
        tagRepository.save(Tag("PostgreSQL"))

        // When
        val response = createPost(author, listOf("postgresql"))

        // Then
        response.body("data.tags", contains("PostgreSQL"))
        assertThat(findTagNames()).containsExactly("PostgreSQL")
    }

    @Test
    @DisplayName("대소문자, 앞의 #, 앞뒤 공백만 다른 이름을 함께 보내면 먼저 적은 표기의 태그 하나만 생긴다")
    fun createPost_sameNameInDifferentForms_createsOneTag() {
        // When
        createPost(author, listOf("Kotlin", "kotlin", " #KOTLIN "))

        // Then
        assertThat(findTagNames()).containsExactly("Kotlin")
    }

    @Test
    @DisplayName("가운데 공백이 다르면 다른 태그다")
    fun createPost_differentInnerSpaces_createsSeparateTags() {
        // When
        createPost(author, listOf("spring boot", "springboot"))

        // Then
        assertThat(findTagNames()).containsExactlyInAnyOrder("spring boot", "springboot")
    }

    @Test
    @DisplayName("대소문자만 다른 태그가 이미 둘이면 먼저 만든 태그로 이어진다")
    fun createPost_twoTagsDifferOnlyInCase_usesOlderTag() {
        // Given
        tagRepository.save(Tag("spring"))
        tagRepository.save(Tag("Spring"))
        jdbcTemplate.update("UPDATE tags SET created_at_utc = created_at_utc - INTERVAL '1 day' WHERE name = 'Spring'")

        // When
        val response = createPost(author, listOf("SPRING"))

        // Then
        response.body("data.tags", contains("Spring"))
        assertThat(findTagNames()).containsExactlyInAnyOrder("Spring", "spring")
    }

    @Test
    @DisplayName("새 태그와 이미 있는 태그를 섞어 보내도 요청한 순서대로 돌려준다")
    fun resolveTags_newAndExistingNames_returnsInRequestedOrder() {
        // Given
        tagRepository.save(Tag("Alpha"))

        // When
        val resolvedTags = tagWriteService.resolveTags(listOf("Zeta", "Alpha"), publisherId = null)

        // Then
        assertThat(resolvedTags.map { it.name }).containsExactly("Zeta", "Alpha")
    }

    @Test
    @DisplayName("태그 이름은 이모지도 한 자로 세어 50자까지 쓰고, 넘으면 거절한다")
    fun createPost_tagNameLength_allowsUpTo50Characters() {
        // When & Then
        createPost(author, listOf("😀".repeat(50)))
        createPost(author, listOf("a".repeat(51)), expectedStatusCode = HttpStatus.BAD_REQUEST)
            .body("status", equalTo(TAG_NAME_TOO_LONG_STATUS))
    }

    @Test
    @DisplayName("서로 다른 태그가 10개를 넘으면 글을 쓸 때도 고칠 때도 태그 개수 오류로 거절한다")
    fun createAndUpdatePost_moreThan10Tags_returnsTagCountExceeded() {
        // Given
        val elevenTagNames = (1..11).map { "tag$it" }
        val postId = createPost(author, listOf("kotlin")).extract().path<String>("data.id")

        // When
        val createResponse = createPost(author, elevenTagNames, expectedStatusCode = HttpStatus.BAD_REQUEST)
        val updateResponse = updatePost(author, postId, mapOf("tags" to elevenTagNames), expectedStatusCode = HttpStatus.BAD_REQUEST)

        // Then
        createResponse.body("status", equalTo(TAG_COUNT_EXCEEDED_STATUS))
        updateResponse.body("status", equalTo(TAG_COUNT_EXCEEDED_STATUS))
        assertThat(findTagNames()).containsExactly("kotlin")
    }

    @Test
    @DisplayName("보낸 이름이 10개를 넘어도 중복을 빼고 10개면 글을 쓸 수 있다")
    fun createPost_10TagsAfterRemovingDuplicates_succeeds() {
        // Given
        val tenTagNames = (1..10).map { "tag$it" }

        // When
        val response = createPost(author, tenTagNames + "#TAG1")

        // Then
        response.body("data.tags", equalTo(tenTagNames))
    }

    @Test
    @DisplayName("보낸 이름이 10개를 넘어도 중복을 빼고 10개면 글을 고칠 수 있다")
    fun updatePost_10TagsAfterRemovingDuplicates_succeeds() {
        // Given
        val tenTagNames = (1..10).map { "tag$it" }
        val postId = createPost(author, listOf("kotlin")).extract().path<String>("data.id")

        // When
        val response = updatePost(author, postId, mapOf("tags" to tenTagNames + "#TAG1"))

        // Then
        response.body("data.tags", equalTo(tenTagNames))
    }

    @Test
    @DisplayName("같은 새 태그로 두 글을 동시에 발행하면 둘 다 성공하고 태그는 하나만 생긴다")
    fun createPost_concurrentlyWithSameNewTag_createsOneTag() {
        // Given
        val otherAuthor = userRepository.saveTestUser()

        // When
        val otherRequest =
            TransactionTemplate(transactionManager).execute {
                postWriteService.createPost(author.id!!, CreatePostRequest(title = "글", content = "본문", tags = listOf("Kotlin")))
                CompletableFuture
                    .supplyAsync { createPost(otherAuthor, listOf("Kotlin")) }
                    .also { awaitRequestWaitingForThisTransaction() }
            }

        // Then
        assertThat(otherRequest).succeedsWithin(10, TimeUnit.SECONDS)
        assertThat(findTagNames()).containsExactly("Kotlin")
    }

    @Test
    @DisplayName("같은 새 태그 둘을 반대 순서로 적은 두 글을 동시에 발행해도 둘 다 성공한다")
    fun createPost_concurrentlyWithSameNewTagsInReverseOrder_succeeds() {
        // Given
        val otherAuthor = userRepository.saveTestUser()

        // When
        val otherRequest =
            TransactionTemplate(transactionManager).execute {
                // 첫 태그만 넣은 순간에 다른 요청이 끼어들게 한다.
                tagRepository.insertIfAbsent(listOf(Tag("a")))
                val waitingRequest =
                    CompletableFuture
                        .supplyAsync { createPost(otherAuthor, listOf("b", "a")) }
                        .also { awaitRequestWaitingForThisTransaction() }
                postWriteService.createPost(author.id!!, CreatePostRequest(title = "글", content = "본문", tags = listOf("a", "b")))
                waitingRequest
            }

        // Then
        assertThat(otherRequest).succeedsWithin(10, TimeUnit.SECONDS)
        assertThat(findTagNames()).containsExactlyInAnyOrder("a", "b")
    }

    @Test
    @DisplayName("아무도 없는 방의 태그로 발행하면 글쓴이가 참여하고, 비공개로 저장하면 참여하지 않는다")
    fun createPost_newTag_joinsAuthorOnlyWhenPublished() {
        // When
        createPost(author, listOf("published"))
        createPost(author, listOf("private"), PostStatusEnum.PRIVATE)

        // Then
        assertThat(findRoomMemberIds("published")).containsExactly(author.id)
        assertThat(findRoomMemberIds("private")).isEmpty()
    }

    @Test
    @DisplayName("초안을 저장할 때는 참여하지 않고, 상태만 바꿔 발행하면 그때 참여한다")
    fun updatePost_draftToPublishedWithoutTags_joinsAuthor() {
        // Given
        val postId = createPost(author, listOf("kotlin"), PostStatusEnum.DRAFT).extract().path<String>("data.id")
        assertThat(findRoomMemberIds("kotlin")).isEmpty()

        // When
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .body(mapOf("status" to PostStatusEnum.PUBLISHED))
            .patch("/api/posts/{postId}", postId)
            .then()
            .statusCode(HttpStatus.OK.value())

        // Then
        assertThat(findRoomMemberIds("kotlin")).containsExactly(author.id)
    }

    @Test
    @DisplayName("발행한 글을 비공개로 바꾸면서 새 태그를 넣으면 그 방에 참여하지 않는다")
    fun updatePost_publishedToPrivateWithNewTag_doesNotJoin() {
        // Given
        val postId = createPost(author, emptyList()).extract().path<String>("data.id")

        // When
        updatePost(author, postId, mapOf("status" to PostStatusEnum.PRIVATE, "tags" to listOf("kotlin")))

        // Then
        assertThat(findRoomMemberIds("kotlin")).isEmpty()
    }

    @Test
    @DisplayName("참여자가 있는 방이나 나간 적이 있는 방의 태그로 발행하면 참여하지 않는다")
    fun createPost_roomWithMemberOrLeftRoom_doesNotJoin() {
        // Given
        val opener = userRepository.saveTestUser()
        createPost(opener, listOf("kotlin"))

        // When & Then
        createPost(author, listOf("kotlin"))
        assertThat(findRoomMemberIds("kotlin")).containsExactly(opener.id)

        jdbcTemplate.update("UPDATE room_members SET joined_at_utc = NULL")
        createPost(opener, listOf("kotlin"))
        assertThat(findRoomMemberIds("kotlin")).isEmpty()
    }

    @Test
    @DisplayName("링크 수집이 만든 태그의 방에는 아무도 참여하지 않는다")
    fun resolveLinkTags_newTag_joinsNobody() {
        // Given
        val batch = LinkCrawlBatch(author, "수집", "https://example.com", "/", "li", "a", "h2", tagNames = "kotlin", cronExpression = "-")

        // When
        linkCrawlLinkCollector.tagResolverFor(batch).resolve()

        // Then
        assertThat(findRoomMemberIds("kotlin")).isEmpty()
    }

    @Test
    @DisplayName("글 쓰기 API 문서의 400 예시에 긴 태그 이름 오류가 있다")
    fun apiDocs_createPost_documentsTagNameTooLong() {
        // When & Then
        given()
            .get("/v3/api-docs")
            .then()
            .statusCode(HttpStatus.OK.value())
            .body(
                "paths.'/api/posts'.post.responses.'400'.content.'application/json'.examples.collect { it.value.value.status }",
                hasItem(TAG_NAME_TOO_LONG_STATUS),
            )
    }

    @Test
    @DisplayName("글 쓰기와 글 고치기 API 문서의 400 예시에 태그 개수 오류가 있다")
    fun apiDocs_createAndUpdatePost_documentTagCountExceeded() {
        // When
        val response = given().get("/v3/api-docs").then().statusCode(HttpStatus.OK.value())

        // Then
        listOf("'/api/posts'.post", "'/api/posts/{postId}'.patch").forEach { operation ->
            response.body(
                "paths.$operation.responses.'400'.content.'application/json'.examples.collect { it.value.value.status }",
                hasItem(TAG_COUNT_EXCEEDED_STATUS),
            )
        }
    }

    private fun createPost(
        author: User,
        tagNames: List<String>,
        status: PostStatusEnum = PostStatusEnum.PUBLISHED,
        expectedStatusCode: HttpStatus = HttpStatus.CREATED,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .body(mapOf("title" to "글", "content" to "본문", "tags" to tagNames, "status" to status))
            .post("/api/posts")
            .then()
            .statusCode(expectedStatusCode.value())

    private fun updatePost(
        author: User,
        postId: String,
        request: Map<String, Any>,
        expectedStatusCode: HttpStatus = HttpStatus.OK,
    ): ValidatableResponse =
        jwtTokenProvider.requestAs(author)
            .contentType(ContentType.JSON)
            .body(request)
            .patch("/api/posts/{postId}", postId)
            .then()
            .statusCode(expectedStatusCode.value())

    private fun awaitRequestWaitingForThisTransaction() {
        await().pollInSameThread().atMost(10, TimeUnit.SECONDS).until {
            jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_locks WHERE pg_backend_pid() = ANY (pg_blocking_pids(pid)))",
                Boolean::class.java,
            )
        }
    }

    private fun findTagNames(): List<String> = jdbcTemplate.queryForList("SELECT name FROM tags", String::class.java)

    private fun findRoomMemberIds(tagName: String): List<UUID> {
        val tagId = jdbcTemplate.queryForObject("SELECT id FROM tags WHERE name = ?", UUID::class.java, tagName)
        return jdbcTemplate.queryForList(
            "SELECT user_id FROM room_members WHERE tag_id = ? AND joined_at_utc IS NOT NULL",
            UUID::class.java,
            tagId,
        )
    }
}
