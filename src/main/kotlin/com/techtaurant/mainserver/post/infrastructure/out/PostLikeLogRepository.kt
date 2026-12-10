package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.entity.PostLikeLog
import java.util.UUID

interface PostLikeLogRepository : PostLikeLogRepositoryCustom {
    override fun save(log: PostLikeLog): PostLikeLog

    override fun delete(log: PostLikeLog)

    override fun deleteAllInBatch()

    override fun findById(id: UUID): java.util.Optional<PostLikeLog>
}
