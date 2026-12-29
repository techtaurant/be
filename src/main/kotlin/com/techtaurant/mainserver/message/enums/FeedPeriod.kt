package com.techtaurant.mainserver.message.enums

enum class FeedPeriod(val days: Long?) {
    WEEK(7),
    MONTH(30),
    YEAR(365),
    ALL(null),
}
