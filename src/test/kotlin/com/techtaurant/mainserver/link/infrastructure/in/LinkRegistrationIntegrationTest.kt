package com.techtaurant.mainserver.link.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.config.LINK_PREVIEW_TASK_EXECUTOR
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.Success
import com.techtaurant.mainserver.link.entity.Link
import com.techtaurant.mainserver.link.infrastructure.out.LinkRepository
import com.techtaurant.mainserver.message.entity.Message
import com.techtaurant.mainserver.message.enums.MessageKind
import com.techtaurant.mainserver.message.infrastructure.out.MessageRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.post.infrastructure.out.TagRepository
import com.techtaurant.mainserver.room.saveTestRoom
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.entity.UserBan
import com.techtaurant.mainserver.user.infrastructure.out.UserBanRepository
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasEntry
import org.hamcrest.Matchers.hasItem
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit.SECONDS

@DisplayName("로그인한 사용자의 링크 등록")
class LinkRegistrationIntegrationTest
    @Autowired
    constructor(
        private val users: UserRepository,
        private val bans: UserBanRepository,
        private val tags: TagRepository,
        private val links: LinkRepository,
        private val messages: MessageRepository,
        private val jwt: JwtTokenProvider,
        private val jdbc: JdbcTemplate,
        private val transactions: TransactionTemplate,
        @Qualifier(LINK_PREVIEW_TASK_EXECUTOR) private val executor: ThreadPoolTaskExecutor,
    ) : IntegrationTest() {
        private val author by lazy { users.saveTestUser() }
        private val rooms by lazy { listOf(tags.saveTestRoom().id!!, tags.saveTestRoom("Java").id!!) }
        private val url = "https://example.com/post"
        private val request by lazy { mapOf("url" to url, "roomIds" to rooms) }
        private val submitted = executor.threadPoolExecutor.taskCount

        @BeforeEach
        fun preparePreview() {
            `when`(pageFetcher.fetch(url)).thenReturn(Success("<title>원문</title>".toByteArray(), "UTF-8", url))
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = [" 한마디 "])
        @DisplayName("두 방에 링크 메시지를 하나 올리고 한마디가 없으면 본문을 비운다")
        fun createLink_twoRooms_returnsCreatedLinkAndMessage(content: String?) {
            // Given
            val body = request + ("roomIds" to rooms + rooms.first())

            // When
            val response = register(if (content == null) body else body + ("content" to content))

            // Then
            response.then().statusCode(201).body("status", equalTo(201))
            val link = links.findAll().single()
            val messageId = singleMessageId()
            val card = mapOf("id" to link.id.toString(), "title" to "post", "canonicalUrl" to url, "conversationCount" to 1)
            val data = mapOf("link" to card, "messageId" to messageId.toString(), "isAlreadyRegistered" to false)
            response.then().body("data", equalTo(data))
            val message = messages.findById(messageId)!!
            assertThat(message.kind).isEqualTo(MessageKind.LINK)
            assertThat(message.authorId).isEqualTo(author.id)
            assertThat(message.content).isEqualTo(content.orEmpty().trim())
            assertThat(message.linkId).isEqualTo(link.id)
            assertThat(messages.findRoomsByMessageIds(listOf(messageId)).getValue(messageId).map { it.id }).isEqualTo(rooms)
            assertThat(link.tags.map { it.id }).containsExactlyInAnyOrderElementsOf(rooms)
            assertOnePreview()
        }

        @ParameterizedTest
        @ValueSource(booleans = [false, true])
        @DisplayName("허용되지 않는 멘션은 새 등록을 취소하고 기존 주소에서는 한마디 없이 원래 링크를 돌려준다")
        fun createLink_disallowedMention_leavesRegistrationUnchanged(existing: Boolean) {
            // Given
            bans.save(UserBan(author, users.saveTestUser(handle = "minjun")))
            val body = request + mapOf("url" to "https://www.example.com/post?utm_source=test", "content" to "@minjun 보세요")
            val link = if (existing) sharedLink() else null
            val before = snapshot()

            // When
            val response = register(body)

            // Then
            if (link == null) {
                response.then().statusCode(400).body("status", equalTo(11008))
            } else {
                val card = mapOf("id" to link.id.toString(), "title" to "기존", "canonicalUrl" to url, "conversationCount" to 2)
                val data = mapOf("link" to card, "messageId" to null, "isAlreadyRegistered" to true)
                response.then().statusCode(200).body("status", equalTo(200)).body("data", equalTo(data))
            }
            assertUnchanged(before)
        }

        @Test
        @DisplayName("두 사람이 동시에 등록하면 한 사람만 새 링크와 메시지를 만들고 다른 사람은 같은 링크를 받는다")
        fun createLink_concurrentUsers_createsOneMessage() {
            // Given
            val writers = listOf(author, users.saveTestUser())
            val body = request

            // When
            val start = CyclicBarrier(2)
            val other =
                CompletableFuture.supplyAsync {
                    start.await(5, SECONDS)
                    register(body, writers.last())
                }
            start.await(5, SECONDS)
            val responses = listOf(register(body, writers.first()), other.get(15, SECONDS)).sortedBy { it.statusCode }

            // Then
            assertThat(responses.map { it.statusCode }).containsExactly(200, 201)
            val id = links.findAll().single().id.toString()
            responses.forEach { it.then().body("status", equalTo(it.statusCode)).body("data.link.id", equalTo(id)) }
            responses.first().then().body("data.isAlreadyRegistered", equalTo(true))
                .body("data.messageId", equalTo<String?>(null))
            responses.last().then().body("data.isAlreadyRegistered", equalTo(false))
            val messageId = singleMessageId()
            assertThat(responses.last().path<String>("data.messageId")).isEqualTo(messageId.toString())
            assertOnePreview()
        }

        @Test
        @DisplayName("한도에 닿으면 새 주소는 거절하고 수집된 주소는 등록자를 바꾸지 않고 돌려준다")
        fun createLink_atLimit_returnsCollectedLinkOnly() {
            // Given
            repeat(50) { links.save(Link("등록", "$url/$it", "", registrantUserId = author.id)) }
            val collected = links.save(Link("수집", url, "", canonicalUrl = url))
            val before = snapshot()

            // When
            val rejected = register(request + ("url" to "$url/new"))
            val existing = register()

            // Then
            rejected.then().statusCode(429).body("status", equalTo(6012))
            existing.then().statusCode(200).body("status", equalTo(200)).body("data.link.id", equalTo(collected.id.toString()))
                .body("data.isAlreadyRegistered", equalTo(true)).body("data.messageId", equalTo<String?>(null))
            assertUnchanged(before)
        }

        @Test
        @DisplayName("주소와 방, 한마디가 유효하지 않으면 아무것도 남지 않고 방 10개와 한마디 2000자까지 허용한다")
        fun createLink_invalidInput_rejectsWithoutSaving() {
            // Given
            val ids = List(11) { tags.saveTestRoom("방$it").id!! }
            val longest = "가".repeat(2000)
            val before = snapshot()

            // When
            val invalid = listOf("roomIds" to emptyList<UUID>(), "roomIds" to ids, "content" to "$longest ")
            val responses = invalid.map { register(request + it) }
            val missing = register(request + ("roomIds" to rooms + UUID.randomUUID()))
            val badUrl = register(request + ("url" to "mailto:a@example.com"))

            // Then
            responses.forEach { it.then().statusCode(400).body("status", equalTo(400)) }
            missing.then().statusCode(400).body("status", equalTo(11006))
            badUrl.then().statusCode(400).body("status", equalTo(6011))
            assertUnchanged(before)
            register(request + mapOf("roomIds" to ids.take(10), "content" to longest)).then().statusCode(201)
            assertOnePreview()
        }

        @Test
        @DisplayName("잠금 대기를 넘기면 409와 잠금 오류 코드를 받는다")
        fun createLink_uncommittedAddress_returnsConflict() {
            // Given
            val body = request
            val user = author

            // When
            val response =
                transactions.execute {
                    links.save(Link("수집", url, "", canonicalUrl = url))
                    CompletableFuture.supplyAsync { register(body, user) }.get(8, SECONDS)
                }!!

            // Then
            response.then().statusCode(409).body("status", equalTo(5003))
        }

        @Test
        @DisplayName("로그인하지 않으면 401, 탈퇴한 사용자의 토큰이면 404를 받는다")
        fun createLink_anonymousOrWithdrawn_rejectsWithoutSaving() {
            // Given
            val withdrawn = users.saveTestUser()
            users.delete(withdrawn)
            val before = snapshot()

            // When
            val anonymous = register(user = null)
            val deleted = register(user = withdrawn)

            // Then
            anonymous.then().statusCode(401).body("status", equalTo(3008))
            deleted.then().statusCode(404).body("status", equalTo(1002))
            assertUnchanged(before)
        }

        @Test
        @DisplayName("링크 등록 문서에 멘션과 잠금, 한도 오류 예시가 나온다")
        fun apiDocs_createLink_documentsErrors() {
            // Given
            val path = "paths.'/api/links'.post"

            // When
            val docs = jwt.requestAs(null).get("/v3/api-docs").then().statusCode(200)

            // Then
            docs.body("$path.operationId", equalTo("createLink"))
            for ((http, code) in listOf(400 to 6011, 400 to 11006, 400 to 11008, 409 to 5003, 429 to 6012)) {
                val examples = "$path.responses.'$http'.content.'application/json'.examples.collect { it.value.value }"
                docs.body(examples, hasItem(hasEntry("status", code)))
            }
        }

        private fun register(
            body: Map<String, Any> = request,
            user: User? = author,
        ) = jwt.requestAs(user).contentType(ContentType.JSON).body(body).post("/api/links")

        private fun sharedLink(): Link {
            val owner = users.saveTestUser().id!!
            val room = tags.saveTestRoom("SQL")
            val link = links.save(Link("기존", url, "", mutableSetOf(room), canonicalUrl = url, registrantUserId = owner))
            repeat(2) { messages.saveRootMessage(Message(MessageKind.LINK, owner, "이전", linkId = link.id), listOf(room.id!!)) }
            return link
        }

        private fun singleMessageId() = jdbc.queryForList("SELECT id FROM messages", UUID::class.java).single()

        private fun snapshot() =
            listOf("links", "link_tags", "messages", "message_rooms", "message_mentions", "notifications")
                .associateWith { jdbc.queryForList("SELECT to_jsonb(t)::text FROM $it t ORDER BY 1", String::class.java) }

        private fun assertUnchanged(before: Map<String, List<String>>) {
            assertThat(snapshot()).isEqualTo(before)
            assertThat(executor.threadPoolExecutor.taskCount).isEqualTo(submitted)
            verifyNoInteractions(pageFetcher)
        }

        private fun assertOnePreview() {
            await().atMost(5, SECONDS).until { executor.threadPoolExecutor.completedTaskCount >= submitted + 1 }
            assertThat(executor.threadPoolExecutor.taskCount).isEqualTo(submitted + 1)
            verify(pageFetcher).fetch(url)
            verifyNoMoreInteractions(pageFetcher)
        }
    }
