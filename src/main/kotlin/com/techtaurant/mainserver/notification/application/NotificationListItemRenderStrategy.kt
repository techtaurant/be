package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.notification.entity.NotificationArgument
import com.techtaurant.mainserver.notification.enums.NotificationTargetType
import com.techtaurant.mainserver.notification.enums.NotificationType
import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.enums.PostStatusEnum
import com.techtaurant.mainserver.user.entity.User
import java.util.UUID

// 알림 타입마다 문구에 필요한 대상 종류를 선언하고, 공통 렌더링 단계가 조회해 넘겨 준 대상으로 문구 재료만 만든다.
// 대상 조회·이미지 URL 해석·다국어 문구 조립은 NotificationListItemRenderer가 목록 전체에 대해 한 번에 처리한다.
interface NotificationListItemRenderStrategy {
    val type: NotificationType

    val requiredTargets: Set<NotificationTargetKey<*>>

    // 대상 조회와 응답에 쓸 인자를 정리한다. 기본은 저장된 인자를 그대로 쓰고, 수신자 자신을 걸러야 하는 타입만 재정의한다.
    fun normalizeArguments(
        arguments: List<NotificationArgument>,
        recipientUserId: UUID,
    ): List<NotificationArgument> = arguments

    fun buildMessage(command: NotificationListItemRenderCommand): NotificationListItemMessage
}

// 렌더 전략이 문구를 만들 때 받는 입력이다. 대상은 키로 꺼내며, 전략이 requiredTargets로 선언하지 않은 키나
// 삭제돼 조회되지 않은 대상은 null을 돌려준다.
class NotificationListItemRenderCommand(
    val arguments: List<NotificationArgument>,
    private val recipientUserId: UUID,
    private val requiredTargets: Set<NotificationTargetKey<*>>,
    private val loadedTargets: LoadedNotificationTargets,
) {
    fun <T : Any> target(key: NotificationTargetKey<T>): T? {
        if (key !in requiredTargets) {
            return null
        }

        return arguments.findTargetId(key.targetType)?.let { targetId -> loadedTargets.find(key, targetId) }
    }

    fun findOrganizationOf(post: Post): Organization? =
        post.organizationId?.let { loadedTargets.find(NotificationTargetKeys.ORGANIZATION, it) }

    fun postTitlePreview(): NotificationContentPreview? = findPostVisibleToRecipient()?.let { NotificationContentPreview.Text(it.title) }

    // 삭제 표시된 댓글의 본문 컬럼에는 원래 글 대신 해시가 들어 있으므로 내보내지 않는다.
    fun commentPreview(): NotificationContentPreview? =
        findPostVisibleToRecipient()
            ?.let { target(NotificationTargetKeys.COMMENT) }
            ?.takeIf { it.deletedAt == null }
            ?.let { NotificationContentPreview.Text(it.content) }

    private fun findPostVisibleToRecipient(): Post? =
        target(NotificationTargetKeys.POST)
            ?.takeIf { it.status == PostStatusEnum.PUBLISHED || it.author.id == recipientUserId }
}

data class NotificationListItemMessage(
    val messageKey: String,
    val messageArguments: List<String>,
    val thumbnailSource: NotificationThumbnailSource,
    val actionMessageKey: String,
    val actionMessageArguments: List<String> = emptyList(),
    val contentPreview: NotificationContentPreview? = null,
)

sealed interface NotificationContentPreview {
    data class Text(
        val text: String,
    ) : NotificationContentPreview

    data class LocalizedMessage(
        val messageKey: String,
    ) : NotificationContentPreview
}

sealed interface NotificationThumbnailSource {
    // 행위자 프로필 이미지를 쓰고, 행위자가 없으면 기본 사용자 이미지로 채운다.
    data class ActorProfileImage(
        val actor: User?,
    ) : NotificationThumbnailSource

    // 게시글 썸네일을 쓰고, 게시글이나 썸네일이 없으면 기본 게시글 이미지로 채운다.
    data class PostThumbnail(
        val post: Post?,
    ) : NotificationThumbnailSource
}

internal fun List<NotificationArgument>.findTargetId(targetType: NotificationTargetType): UUID? =
    firstOrNull { it.targetType == targetType }?.targetId
