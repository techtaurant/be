package com.techtaurant.mainserver.post.infrastructure.out

import java.util.UUID

interface PostCoauthorRepository {
    // 글에 공동 저자를 더한다. 이미 공동 저자인 사용자는 건너뛰고, 새로 더한 수를 돌려준다.
    fun saveCoauthors(
        postId: UUID,
        coauthorIds: Collection<UUID>,
    ): Int

    // 글의 공동 저자 ID를 지정된 시각 순으로 돌려주고, 같은 시각에 지정된 사람끼리는 사용자 ID 순이다.
    fun findCoauthorIdsByPostId(postId: UUID): List<UUID>

    // 사용자가 공동 저자인 글 ID를 최근에 지정된 순서대로 돌려준다.
    fun findPostIdsByCoauthorId(coauthorId: UUID): List<UUID>
}
