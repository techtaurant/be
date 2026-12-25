package com.techtaurant.mainserver.post.dto

import com.techtaurant.mainserver.user.entity.User
import io.swagger.v3.oas.annotations.media.Schema
import java.util.UUID

@Schema(description = "게시물 공동 저자 정보")
data class PostCoauthorResponse(
    @field:Schema(description = "공동 저자 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    val id: UUID,
    @field:Schema(description = "공동 저자 이름", requiredMode = Schema.RequiredMode.REQUIRED)
    val name: String,
    @field:Schema(description = "공동 저자 프로필 이미지 URL", requiredMode = Schema.RequiredMode.REQUIRED)
    val profileImageUrl: String,
) {
    companion object {
        fun from(
            user: User,
            profileImageUrl: String,
        ): PostCoauthorResponse =
            PostCoauthorResponse(
                id = user.id!!,
                name = user.name,
                profileImageUrl = profileImageUrl,
            )
    }
}
