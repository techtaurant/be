package com.techtaurant.mainserver.post.infrastructure.out

import com.techtaurant.mainserver.post.entity.Tag
import java.util.Optional
import java.util.UUID

interface TagRepository {
    fun save(tag: Tag): Tag

    fun saveAndFlush(tag: Tag): Tag

    fun findById(id: UUID): Optional<Tag>

    fun findByName(name: String): Tag?

    fun insertIfAbsent(tags: List<Tag>)

    // 대소문자만 다른 태그를 모두 먼저 만든 순서대로 돌려준다.
    fun findByNameIgnoreCaseIn(names: Collection<String>): List<Tag>

    fun findAllWithPostCount(
        name: String?,
        limit: Int,
    ): List<TagWithPostCountProjection>

    /**
     * 커서 기반 페이지네이션으로 태그 목록 조회
     *
     * 정렬: postCount DESC, id ASC (게시물 많은 순, 동점이면 id 순)
     * 커서: 마지막으로 조회한 태그의 (postCount, id) 조합
     *
     * 다음 페이지 조건:
     * - postCount가 커서보다 작거나
     * - postCount가 같으면 id가 커서보다 큰 항목
     */
    fun findAllWithPostCountAfterCursor(
        name: String?,
        lastPostCount: Long,
        lastTagId: UUID,
        limit: Int,
    ): List<TagWithPostCountProjection>
}
