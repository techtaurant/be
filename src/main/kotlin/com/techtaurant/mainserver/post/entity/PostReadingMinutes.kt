package com.techtaurant.mainserver.post.entity

private const val CHARACTERS_PER_READING_MINUTE = 500

fun calculateReadingMinutes(characterCount: Int): Int = (characterCount + CHARACTERS_PER_READING_MINUTE - 1) / CHARACTERS_PER_READING_MINUTE
