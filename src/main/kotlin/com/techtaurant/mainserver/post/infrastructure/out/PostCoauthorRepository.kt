package com.techtaurant.mainserver.post.infrastructure.out

import java.util.UUID

interface PostCoauthorRepository {
    // 글에 공동 저자를 더한다. 이미 공동 저자인 사용자는 건너뛰고, 새로 더한 수를 돌려준다.
    fun saveCoauthors(
        postId: UUID,
        coauthorIds: Collection<UUID>,
    ): Int

    // 글의 공동 저자 중 남길 사용자를 뺀 나머지를 지우고, 지운 수를 돌려준다.
    fun deleteCoauthorsExcept(
        postId: UUID,
        keptCoauthorIds: Collection<UUID>,
    ): Int

    // 글의 공동 저자 ID를 지정된 시각 순으로 돌려주고, 같은 시각에 지정된 사람끼리는 사용자 ID 순이다.
    fun findCoauthorIdsByPostId(postId: UUID): List<UUID>

    // 여러 글의 공동 저자 ID를 한 번에 읽어 글 ID별로 돌려준다. 글마다 순서는 findCoauthorIdsByPostId와 같고, 공동 저자가 없는 글은 빠진다.
    fun findCoauthorIdsByPostIds(postIds: Collection<UUID>): Map<UUID, List<UUID>>

    // 사용자가 공동 저자인 글 ID를 최근에 지정된 순서대로 돌려준다.
    fun findPostIdsByCoauthorId(coauthorId: UUID): List<UUID>

    // 주어진 글 중 사용자가 공동 저자인 글 ID를 돌려준다.
    fun findPostIdsByCoauthorIdAndPostIdIn(
        coauthorId: UUID,
        postIds: Collection<UUID>,
    ): List<UUID>
}
