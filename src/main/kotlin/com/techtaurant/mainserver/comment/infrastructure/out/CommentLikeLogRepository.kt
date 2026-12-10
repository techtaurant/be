package com.techtaurant.mainserver.comment.infrastructure.out

import com.techtaurant.mainserver.comment.entity.CommentLikeLog

interface CommentLikeLogRepository : CommentLikeLogRepositoryCustom {
    override fun save(log: CommentLikeLog): CommentLikeLog

    override fun delete(log: CommentLikeLog)
}
