package com.techtaurant.mainserver.message.infrastructure.out

import com.techtaurant.mainserver.message.dto.FeedCursor
import com.techtaurant.mainserver.message.enums.FeedPeriod
import com.techtaurant.mainserver.message.enums.FeedSortType
import com.techtaurant.mainserver.message.enums.MessageKind
import java.util.UUID

interface FeedRepository {
    /**
     * 볼 수 있는 맨 위 메시지를 [sort]의 순서로 [cursor] 다음부터 고른다. 본문은 읽지 않고 메시지마다 그 자리의 커서만 준다.
     * [kinds]가 없거나 비어 있으면 모든 종류를 고른다. [cursor]는 [sort]로 만든 것이어야 한다.
     * [followerId]가 있으면 그 사람이 팔로우한 사람의 메시지와 팔로우한 조직의 글만 고른다.
     */
    fun findMessageCursors(
        viewerId: UUID?,
        kinds: List<MessageKind>?,
        sort: FeedSortType,
        period: FeedPeriod,
        cursor: FeedCursor?,
        limit: Int,
        followerId: UUID? = null,
    ): List<FeedCursor>
}
