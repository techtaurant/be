package com.techtaurant.mainserver.notification.infrastructure.`in`

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.enums.OrganizationRole
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationMemberRepository
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository
import com.techtaurant.mainserver.organization.requestAs
import com.techtaurant.mainserver.organization.saveTestMember
import com.techtaurant.mainserver.organization.saveTestOrganization
import com.techtaurant.mainserver.organization.saveTestUser
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider
import com.techtaurant.mainserver.user.entity.User
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("알림 행에 보일 사람·문구·본문 일부 통합 테스트")
class NotificationListItemIntegrationTest : IntegrationTest() {
    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var organizationRepository: OrganizationRepository

    @Autowired
    private lateinit var organizationMemberRepository: OrganizationMemberRepository

    @Autowired
    private lateinit var jwtTokenProvider: JwtTokenProvider

    private lateinit var recipient: User
    private lateinit var actor: User

    @BeforeEach
    fun saveUsers() {
        recipient = userRepository.saveTestUser()
        actor = userRepository.saveTestUser()
    }

    @Test
    @DisplayName("다른 사람이 내 글에 댓글을 달면 댓글을 단 사람의 이름, 짧은 문구, 댓글 내용이 온다")
    fun getMyNotifications_postComment_returnsActorAndActionTextAndCommentContent() {
        // Given
        val postId = publishPost(recipient, "JPA 정리")
        createComment(actor, postId, "저희는 DTO 매핑부터 옮겼어요.")

        // When
        val notification = getNotifications(recipient).single()

        // Then
        assertThat(actorOf(notification)?.get("name")).isEqualTo(actor.name)
        assertThat(notification["actionText"]).isEqualTo("내 글에 댓글을 남겼어요")
        assertThat(notification["contentPreview"]).isEqualTo("저희는 DTO 매핑부터 옮겼어요.")
    }

    @Test
    @DisplayName("프로필 이미지가 없는 사람의 알림은 기본 이미지 주소 대신 null을 주고, 기존 썸네일은 기본 이미지 그대로다")
    fun getMyNotifications_actorWithoutProfileImage_returnsNullProfileImageUrl() {
        // Given
        val actorWithoutImage = userRepository.save(userRepository.saveTestUser().apply { profileImageUrl = "" })
        followUser(actorWithoutImage, recipient)

        // When
        val notification = getNotifications(recipient).single()

        // Then
        assertThat(actorOf(notification)).isEqualTo(
            mapOf(
                "id" to actorWithoutImage.id.toString(),
                "name" to actorWithoutImage.name,
                "handle" to actorWithoutImage.handle,
                "profileImageUrl" to null,
                "isAgent" to false,
            ),
        )
        assertThat(notification["thumbnailUrl"].toString()).endsWith("/static/images/user-thumbnail.png")
    }

    @Test
    @DisplayName("댓글·답글·추천 알림은 100자 넘는 미리보기를 줄이고 삭제 표시 후 남은 알림에서는 내용을 숨긴다")
    fun getMyNotifications_remainingAfterCommentSoftDelete_hidesPreviouslyTruncatedPreview(
        @Autowired jdbcTemplate: JdbcTemplate,
    ) {
        // Given
        val first100Characters = "가".repeat(100)
        val longContent = first100Characters + "나".repeat(50)
        val postId = publishPost(recipient, "JPA 정리")
        val myCommentId = createComment(recipient, postId, longContent)
        val commentId = createComment(actor, postId, longContent)
        val replyId = createComment(actor, postId, first100Characters, parentId = myCommentId)
        likeComment(actor, myCommentId)
        val previewsBeforeDeletion = getContentPreviewsByType(recipient)

        // When
        val updated =
            jdbcTemplate.update(
                "UPDATE comments SET deleted_at_utc = now() WHERE id IN (?, ?, ?)",
                UUID.fromString(commentId),
                UUID.fromString(replyId),
                UUID.fromString(myCommentId),
            )

        // Then
        assertThat(updated).isEqualTo(3)
        assertThat(previewsBeforeDeletion).isEqualTo(
            mapOf(
                "POST_COMMENT" to "$first100Characters...",
                "COMMENT_REPLY" to first100Characters,
                "COMMENT_LIKE" to "$first100Characters...",
            ),
        )
        assertThat(getContentPreviewsByType(recipient)).isEqualTo(
            mapOf("POST_COMMENT" to null, "COMMENT_REPLY" to null, "COMMENT_LIKE" to null),
        )
    }

    @Test
    @DisplayName("초대 알림은 가입 요청을 받지 않는 조직이면 초대로만 들어올 수 있다고 알리고, 받는 조직이면 수락하면 할 수 있는 일만 알린다")
    fun getMyNotifications_organizationInvite_returnsGuideByJoinRequestSetting() {
        // Given
        val inviteOnlyOrganization =
            organizationRepository.save(organizationRepository.saveTestOrganization("테크식당").apply { isAcceptingJoinRequests = false })
        val openOrganization = organizationRepository.saveTestOrganization("데브다방")
        inviteToOrganization(inviteOnlyOrganization)
        inviteToOrganization(openOrganization)

        // When
        val notifications = getNotifications(recipient)

        // Then
        assertThat(notifications.associate { it["actionText"] to it["contentPreview"] }).isEqualTo(
            mapOf(
                "테크식당 조직에 초대했어요" to "초대로만 들어올 수 있는 조직이에요. 수락하면 멤버로 글을 쓸 수 있어요.",
                "데브다방 조직에 초대했어요" to "수락하면 멤버로 글을 쓸 수 있어요.",
            ),
        )
    }

    @Test
    @DisplayName("글을 비공개로 바꾸면 글쓴이가 받은 댓글 알림에만 내용이 남고, 팔로워가 받은 새 글 알림과 다른 사람이 받은 답글 알림에서는 사라진다")
    fun getMyNotifications_postChangedToPrivate_keepsPreviewOnlyForPostAuthor() {
        // Given
        val author = recipient
        val follower = userRepository.saveTestUser()
        val commenter = actor
        followUser(follower, author)
        val postId = publishPost(author, "비공개로 바꿀 글")
        val commentId = createComment(commenter, postId, "글쓴이에게 단 댓글")
        createComment(author, postId, "댓글에 단 답글", parentId = commentId)
        val followerPreviewsBeforeChange = getContentPreviewsByType(follower)
        val commenterPreviewsBeforeChange = getContentPreviewsByType(commenter)

        // When
        changePostToPrivate(author, postId)

        // Then
        assertThat(followerPreviewsBeforeChange).isEqualTo(mapOf("FOLLOWER_POST" to "비공개로 바꿀 글"))
        assertThat(commenterPreviewsBeforeChange).isEqualTo(mapOf("COMMENT_REPLY" to "댓글에 단 답글"))
        assertThat(getContentPreviewsByType(follower)).isEqualTo(mapOf("FOLLOWER_POST" to null))
        assertThat(getContentPreviewsByType(commenter)).isEqualTo(mapOf("COMMENT_REPLY" to null))
        assertThat(getContentPreviewsByType(author)).isEqualTo(mapOf("FOLLOW" to null, "POST_COMMENT" to "글쓴이에게 단 댓글"))
    }

    @Test
    @DisplayName("일본어로 팔로우 알림을 조회하면 짧은 문구가 일본어로 온다")
    fun getMyNotifications_withJapanese_returnsJapaneseActionText() {
        // Given
        followUser(actor, recipient)

        // When
        val notification = getNotifications(recipient, language = "ja").single()

        // Then
        assertThat(notification["actionText"]).isEqualTo("あなたをフォローしました")
    }

    private fun getNotifications(
        user: User,
        language: String = "ko",
    ): List<Map<String, Any?>> {
        val response = jwtTokenProvider.requestAs(user).header("Accept-Language", language).get("/api/notifications")
        assertThat(response.statusCode).isEqualTo(200)
        return response.jsonPath().getList("data.content")
    }

    private fun getContentPreviewsByType(user: User): Map<Any?, Any?> =
        getNotifications(user).associate { it["type"] to it["contentPreview"] }

    private fun actorOf(notification: Map<String, Any?>): Map<*, *>? = notification["actor"] as Map<*, *>?

    private fun publishPost(
        author: User,
        title: String,
    ): String =
        postAs(author, "/api/posts", mapOf("title" to title, "content" to "본문", "status" to "PUBLISHED")).jsonPath().getString("data.id")

    private fun changePostToPrivate(
        author: User,
        postId: String,
    ) {
        val response =
            jwtTokenProvider.requestAs(author).contentType(ContentType.JSON).body(mapOf("status" to "PRIVATE")).patch("/api/posts/$postId")
        assertThat(response.statusCode).isEqualTo(200)
    }

    private fun createComment(
        author: User,
        postId: String,
        content: String,
        parentId: String? = null,
    ): String =
        postAs(author, "/api/comments", mapOf("postId" to postId, "content" to content, "parentId" to parentId))
            .jsonPath()
            .getString("data.id")

    private fun likeComment(
        user: User,
        commentId: String,
    ) {
        postAs(user, "/api/comments/$commentId/like", mapOf("likeStatus" to "LIKE"))
    }

    private fun followUser(
        follower: User,
        targetUser: User,
    ) {
        postAs(follower, "/api/users/${targetUser.id}/follow", emptyMap<String, Any>())
    }

    private fun inviteToOrganization(organization: Organization) {
        organizationMemberRepository.saveTestMember(organization, actor, OrganizationRole.ADMIN)
        postAs(
            actor,
            "/api/organizations/${organization.id}/invites",
            mapOf("inviteeUserIds" to listOf(recipient.id), "role" to OrganizationRole.MEMBER.name),
        )
    }

    private fun postAs(
        user: User,
        requestPath: String,
        body: Map<String, Any?>,
    ): Response {
        val response = jwtTokenProvider.requestAs(user).contentType(ContentType.JSON).body(body).post(requestPath)
        assertThat(response.statusCode).isIn(200, 201)
        return response
    }
}
