package com.techtaurant.mainserver.search.dto

class SearchKeyword(keyword: String) {
    val value: String = keyword.trim().lowercase()

    // 이모지는 String.length로 세면 두 글자가 된다.
    val isSingleCharacter: Boolean = value.codePointCount(0, value.length) == 1
}
