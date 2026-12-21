package com.techtaurant.mainserver.notification.application

import java.util.Locale
import java.util.UUID
import com.techtaurant.mainserver.notification.application.NotificationPayloadService.NotificationPayloadMedia as JavaNotificationPayloadMedia

// Java로 옮긴 타입을 Kotlin 테스트가 예전 호출 모양 그대로 부를 수 있게 넘겨 주는 shim이다. 테스트를 Java로 옮기면 지운다.
// locale을 생략한 shim은 Java의 locale 생략 오버로드로 위임한다. Java가 된 호출부(PostWriteService 등)도 그 오버로드를 부르므로, MockK 검증이 같은 메서드를 보게 된다.

fun NotificationWriteService.createPostCommentNotification(
    actorUserId: UUID,
    recipientUserId: UUID,
    postId: UUID,
    commentId: UUID,
    locale: Locale?,
): UUID = this.createPostCommentNotification(actorUserId, recipientUserId, postId, commentId, locale)

fun NotificationWriteService.createCommentReplyNotification(
    actorUserId: UUID,
    recipientUserId: UUID,
    postId: UUID,
    commentId: UUID,
    locale: Locale?,
): UUID = this.createCommentReplyNotification(actorUserId, recipientUserId, postId, commentId, locale)

fun NotificationWriteService.createFollowerPostNotification(
    actorUserId: UUID,
    recipientUserIds: List<UUID>,
    postId: UUID,
): UUID = this.createFollowerPostNotification(actorUserId, recipientUserIds, postId)

fun NotificationWriteService.createFollowerPostNotification(
    actorUserId: UUID,
    recipientUserIds: List<UUID>,
    postId: UUID,
    locale: Locale?,
): UUID = this.createFollowerPostNotification(actorUserId, recipientUserIds, postId, locale)

fun NotificationWriteService.createFollowNotification(
    actorUserId: UUID,
    recipientUserId: UUID,
    locale: Locale?,
): UUID = this.createFollowNotification(actorUserId, recipientUserId, locale)

fun NotificationWriteService.createPostLikeNotification(
    actorUserId: UUID,
    recipientUserId: UUID,
    postId: UUID,
): UUID = this.createPostLikeNotification(actorUserId, recipientUserId, postId)

fun NotificationWriteService.createCommentLikeNotification(
    actorUserId: UUID,
    recipientUserId: UUID,
    postId: UUID,
    commentId: UUID,
): UUID = this.createCommentLikeNotification(actorUserId, recipientUserId, postId, commentId)

fun NotificationWriteService.deletePostLikeNotification(
    actorUserId: UUID,
    postId: UUID,
) = this.deletePostLikeNotification(actorUserId, postId)

fun NotificationWriteService.deleteCommentLikeNotification(
    actorUserId: UUID,
    commentId: UUID,
) = this.deleteCommentLikeNotification(actorUserId, commentId)

fun NotificationPayloadService.buildPayload(
    messageKey: String,
    messageArguments: List<String>,
    locale: Locale?,
): String = this.buildPayload(messageKey, messageArguments, locale)

object NotificationPayloadServiceNestedConstructors {
    @Suppress("ktlint:standard:function-naming")
    fun NotificationPayloadMedia(url: String): JavaNotificationPayloadMedia = JavaNotificationPayloadMedia.builder().url(url).build()
}

@Suppress("ktlint:standard:property-naming")
val NotificationPayloadService = NotificationPayloadServiceNestedConstructors
