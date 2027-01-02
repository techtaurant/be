package com.techtaurant.mainserver.search.infrastructure.out

import com.techtaurant.mainserver.common.jooq.LIKE_ESCAPE_CHAR
import com.techtaurant.mainserver.common.jooq.containsIgnoreCase
import com.techtaurant.mainserver.common.jooq.escapeLikeWildcards
import com.techtaurant.mainserver.search.dto.SearchCursor
import com.techtaurant.mainserver.search.dto.SearchKeyword
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.ZoneOffset

@Repository
class SearchMatchJooqRepository(
    private val dsl: DSLContext,
) : SearchMatchRepository {
    override fun findMatches(
        target: SearchTarget,
        keyword: SearchKeyword,
        cursor: SearchCursor?,
        limit: Int,
    ): SearchMatches {
        val nameMatchScore = nameMatchScore(target, keyword)
        val sortableScore = nameMatchScore.`as`("name_match_score")
        val totalCount = DSL.count().over()
        val conditions = mutableListOf(matchCondition(target, keyword), target.visibilityCondition)
        cursor?.let {
            conditions +=
                DSL.row(nameMatchScore, target.createdAtField, target.idField)
                    .lt(it.nameMatchScore, it.createdAt.atOffset(ZoneOffset.UTC), it.id)
        }

        val records =
            dsl.select(target.idField, target.createdAtField, sortableScore, totalCount)
                .from(target.table)
                .where(conditions)
                .orderBy(sortableScore.desc(), target.createdAtField.desc(), target.idField.desc())
                .limit(limit)
                .fetch()

        return SearchMatches(
            totalCount = records.firstOrNull()?.value4() ?: 0,
            matches =
                records.map { record ->
                    SearchMatch(
                        id = requireNotNull(record.value1()),
                        nameMatchScore = record.value3(),
                        createdAt = requireNotNull(record.value2()).toInstant(),
                    )
                },
        )
    }

    private fun matchCondition(
        target: SearchTarget,
        keyword: SearchKeyword,
    ): Condition {
        // PostgreSQL은 FALSE OR 뒤의 IN을 조인으로 바꾸지 못해 맨 위 메시지를 모두 읽는다.
        if (target.nameFields.isEmpty()) {
            return if (keyword.isSingleCharacter) DSL.falseCondition() else target.otherMatchCondition(dsl, keyword)
        }

        val nameMatchCondition = anyName(target) { containsIgnoreCase(it, keyword.value) }
        return if (keyword.isSingleCharacter) nameMatchCondition else nameMatchCondition.or(target.otherMatchCondition(dsl, keyword))
    }

    private fun nameMatchScore(
        target: SearchTarget,
        keyword: SearchKeyword,
    ): Field<Int> {
        if (target.nameFields.isEmpty()) return DSL.inline(0)

        return DSL.`when`(anyName(target) { DSL.lower(it).eq(keyword.value) }, 3)
            .`when`(anyName(target) { DSL.lower(it).like("${escapeLikeWildcards(keyword.value)}%", LIKE_ESCAPE_CHAR) }, 2)
            .`when`(anyName(target) { containsIgnoreCase(it, keyword.value) }, 1)
            .otherwise(0)
    }

    private fun anyName(
        target: SearchTarget,
        matches: (Field<String?>) -> Condition,
    ): Condition = DSL.or(target.nameFields.map(matches))
}
