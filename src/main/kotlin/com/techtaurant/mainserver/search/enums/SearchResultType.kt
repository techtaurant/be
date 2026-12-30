package com.techtaurant.mainserver.search.enums

// 적은 순서가 점수가 같을 때 앞선 종류이고, 화면의 탭 순서와 같다.
enum class SearchResultType {
    POST,
    MESSAGE,
    LINK,
    ROOM,
    ORGANIZATION,
    USER,
}
