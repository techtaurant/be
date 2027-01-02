package com.techtaurant.mainserver.post.application

data class PostLine(
    val id: String,
    val lineNumber: Int,
    val content: String,
    val isCode: Boolean,
)
