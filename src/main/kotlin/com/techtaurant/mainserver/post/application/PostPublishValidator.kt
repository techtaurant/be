package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.post.enums.PostStatus

object PostPublishValidator {
    private const val MAX_CATEGORY_DEPTH = 5

    fun validateTitleAndContent(
        title: String?,
        content: String?,
    ) {
        if (title.isNullOrBlank()) throw ApiException(PostStatus.TITLE_REQUIRED)
        if (content.isNullOrBlank()) throw ApiException(PostStatus.CONTENT_REQUIRED)
    }

    fun validateCategoryDepth(categoryPath: String): List<String> {
        val segments = categoryPath.split("/").filter { it.isNotBlank() }
        if (segments.size > MAX_CATEGORY_DEPTH) {
            throw ApiException(PostStatus.CATEGORY_DEPTH_EXCEEDED)
        }
        return segments
    }
}
