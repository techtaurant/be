package com.techtaurant.mainserver.link.application

sealed interface PublicWebPageFetchResult {
    data class Success(val html: ByteArray, val charset: String?, val finalUrl: String) : PublicWebPageFetchResult

    data class PermanentFailure(val reason: String) : PublicWebPageFetchResult

    data class TemporaryFailure(val reason: String) : PublicWebPageFetchResult
}
