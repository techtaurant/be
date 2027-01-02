package com.techtaurant.mainserver.post

import com.techtaurant.mainserver.post.entity.Category
import com.techtaurant.mainserver.post.infrastructure.out.CategoryRepository
import com.techtaurant.mainserver.user.entity.User

fun CategoryRepository.saveTestCategory(
    user: User,
    name: String,
    parent: Category? = null,
): Category =
    save(
        Category(
            user = user,
            name = name,
            path = parent?.let { "${it.path}/$name" } ?: name,
            depth = (parent?.depth ?: 0) + 1,
            parent = parent,
        ),
    )
