package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.dto.FeedCursor
import java.util.UUID

interface FeedRepository {
    /** 볼 수 있는 맨 위 메시지를 최신순으로 [cursor] 다음부터 고른다. 본문은 읽지 않고 메시지마다 그 자리의 커서만 준다. */
    fun findLatestMessageCursors(
        viewerId: UUID?,
        cursor: FeedCursor?,
        limit: Int,
    ): List<FeedCursor>
}
