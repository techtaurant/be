package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import io.mockk.every
import io.mockk.mockk

// 공동 저자를 다루지 않는 단위 테스트에서 어떤 글에도 공동 저자가 없는 저장소로 쓴다.
fun emptyPostCoauthorRepository(): PostCoauthorRepository =
    mockk {
        every { saveCoauthors(any(), any()) } returns 0
        every { findCoauthorIdsByPostId(any()) } returns emptyList()
        every { findCoauthorIdsByPostIds(any()) } returns emptyMap()
        every { findPostIdsByCoauthorIdAndPostIdIn(any(), any()) } returns emptyList()
    }
