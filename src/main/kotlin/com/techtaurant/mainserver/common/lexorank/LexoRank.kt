package com.techtaurant.mainserver.common.lexorank

/**
 * Jira LexoRank 형식(`버킷|정수부 6자리:소수부`, 0-9a-z)의 순서 문자열을 다룬다.
 *
 * 정수부를 6자리로 고정하고 소수부 끝의 0을 허용하지 않아야 바이트 순서 문자열 비교가 LexoRank 비교와 같아진다.
 * 사이 값 계산은 클라이언트가 하고, 서버는 형식을 확인하고 맨 뒤에 담을 때의 다음 값만 만든다.
 */
object LexoRank {
    const val PATTERN = "^[0-2]\\|[0-9a-z]{6}:([0-9a-z]*[1-9a-z])?$"

    // 빈 목록의 첫 글은 가운데 값에서 시작해 앞뒤로 모두 끼워 넣을 여유를 둔다.
    const val INITIAL = "0|hzzzzz:"

    private const val RADIX = 36
    private const val INTEGER_LENGTH = 6
    private const val NEXT_STEP = 8L
    private val MAX_INTEGER = "z".repeat(INTEGER_LENGTH).toLong(RADIX)
    private val RANK_REGEX = Regex(PATTERN)

    /**
     * 주어진 rank 바로 뒤에 올 값을 정수부를 8 늘려 만든다(LexoRank genNext와 같은 간격).
     * 정수부가 이미 최대라 더 늘릴 수 없으면 같은 rank를 돌려주고, 겹친 순서는 호출하는 쪽의 보조 정렬에 맡긴다.
     */
    fun next(rank: String): String {
        require(RANK_REGEX.matches(rank)) { "LexoRank 형식이 아닙니다: $rank" }
        val bucket = rank.substringBefore('|')
        val integer = rank.substringAfter('|').substringBefore(':').toLong(RADIX)
        if (integer + NEXT_STEP > MAX_INTEGER) {
            return rank
        }
        val nextInteger = (integer + NEXT_STEP).toString(RADIX).padStart(INTEGER_LENGTH, '0')
        return "$bucket|$nextInteger:"
    }
}
