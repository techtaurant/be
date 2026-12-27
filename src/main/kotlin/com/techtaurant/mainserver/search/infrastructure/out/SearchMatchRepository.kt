package com.techtaurant.mainserver.search.infrastructure.out

import com.techtaurant.mainserver.search.dto.SearchCursor
import com.techtaurant.mainserver.search.dto.SearchKeyword
import java.time.Instant
import java.util.UUID

interface SearchMatchRepository {
    /**
     * @param limit 조회 개수 (hasNext 판별을 위해 보통 size + 1을 전달)
     */
    fun findMatches(
        target: SearchTarget,
        keyword: SearchKeyword,
        cursor: SearchCursor?,
        limit: Int,
    ): SearchMatches
}

/**
 * @property totalCount 맞는 전체 수 (커서가 있으면 남은 수가 되므로 첫 페이지에서만 쓴다)
 */
data class SearchMatches(
    val totalCount: Int,
    val matches: List<SearchMatch>,
)

data class SearchMatch(
    val id: UUID,
    val nameMatchScore: Int,
    val createdAt: Instant,
)
