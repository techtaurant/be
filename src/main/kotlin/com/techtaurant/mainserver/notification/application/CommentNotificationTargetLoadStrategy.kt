package com.techtaurant.mainserver.notification.application

import com.techtaurant.mainserver.comment.entity.Comment
import com.techtaurant.mainserver.comment.enums.CommentStatus
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepository
import com.techtaurant.mainserver.common.status.StatusIfs
import org.springframework.stereotype.Component
import java.util.UUID

// 댓글 단건 조회(findById)와 같이 삭제 표시된 댓글도 포함해 조회한다.
@Component
internal class CommentNotificationTargetLoadStrategy(
    private val commentRepository: CommentRepository,
) : NotificationTargetLoadStrategy<Comment> {
    override val key: NotificationTargetKey<Comment> = NotificationTargetKeys.COMMENT

    override val targetNotFoundStatus: StatusIfs = CommentStatus.COMMENT_NOT_FOUND

    override fun load(targetIds: Collection<UUID>): Map<UUID, Comment> {
        if (targetIds.isEmpty()) {
            return emptyMap()
        }

        return commentRepository.findCommentsByIdsIncludingDeleted(targetIds.distinct()).associateBy { it.id!! }
    }
}
