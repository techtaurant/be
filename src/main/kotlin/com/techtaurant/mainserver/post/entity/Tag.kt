package com.techtaurant.mainserver.post.entity

import com.techtaurant.mainserver.common.base.EntityBase
import com.techtaurant.mainserver.common.exception.ApiException
import com.techtaurant.mainserver.post.enums.TagStatus

private const val MAX_TAG_NAME_LENGTH = 50

/**
 * 태그 엔티티
 *
 * @property name 태그 이름
 */
class Tag(
    var name: String,
) : EntityBase()

fun normalizeTagName(rawName: String): String = rawName.trim().trimStart('#').trim()

fun isTagNameTooLong(name: String): Boolean = name.codePointCount(0, name.length) > MAX_TAG_NAME_LENGTH

fun validateTagNameLength(name: String) {
    if (isTagNameTooLong(name)) {
        throw ApiException(TagStatus.TAG_NAME_TOO_LONG)
    }
}
