package com.techtaurant.mainserver.common.lexorank

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@DisplayName("LexoRank 순서 문자열")
class LexoRankTest {
    @Test
    @DisplayName("다음 rank는 정수부를 8 늘리고 소수부를 버린다")
    fun nextIncreasesIntegerPart() {
        assertThat(LexoRank.next("0|hzzzzz:")).isEqualTo("0|i00007:")
        assertThat(LexoRank.next("1|000000:abc")).isEqualTo("1|000008:")
    }

    @Test
    @DisplayName("정수부가 최대에 가까워 더 늘릴 수 없으면 같은 rank를 돌려준다")
    fun nextReturnsSameRankAtMaximum() {
        assertThat(LexoRank.next("0|zzzzzt:")).isEqualTo("0|zzzzzt:")
        assertThat(LexoRank.next("0|zzzzzr:")).isEqualTo("0|zzzzzz:")
    }

    @ParameterizedTest
    @ValueSource(strings = ["0|hzzzzz:", "0|hzzzzz:i", "2|000000:01"])
    @DisplayName("버킷 0~2, 6자리 정수부, 끝이 0이 아닌 소수부는 올바른 형식이다")
    fun acceptsValidRanks(rank: String) {
        assertThat(Regex(LexoRank.PATTERN).matches(rank)).isTrue()
    }

    @ParameterizedTest
    @ValueSource(strings = ["0|hzzzzz", "0|hzzzzz:0", "0|hzzzz:", "3|hzzzzz:", "0|HZZZZZ:", "abc"])
    @DisplayName("콜론이 없거나 소수부가 0으로 끝나거나 정수부 길이·버킷·대소문자가 다르면 형식 오류다")
    fun rejectsInvalidRanks(rank: String) {
        assertThat(Regex(LexoRank.PATTERN).matches(rank)).isFalse()
        assertThatThrownBy { LexoRank.next(rank) }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
