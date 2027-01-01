package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.post.dto.PostCoauthorResponse
import com.techtaurant.mainserver.post.dto.PostDraftSettingsResponse
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.post.infrastructure.out.PostDraftSettingsRepository
import com.techtaurant.mainserver.user.application.UserProfileImageResolver
import com.techtaurant.mainserver.user.application.UserSummaryReadService
import org.springframework.stereotype.Component

@Component
class PostDraftSettingsResolver(
    private val postDraftSettingsRepository: PostDraftSettingsRepository,
    private val postCoauthorRepository: PostCoauthorRepository,
    private val userSummaryReadService: UserSummaryReadService,
    private val userProfileImageResolver: UserProfileImageResolver,
) {
    fun resolve(draft: Post): ResolvedDraftSettings {
        val postId = draft.id!!
        val saved = postDraftSettingsRepository.findByPostId(postId)
        val linkedIds = postCoauthorRepository.findCoauthorIdsByPostId(postId)
        val users = userSummaryReadService.getUserSummaries(linkedIds + saved?.coauthorIds.orEmpty())
        val linked = linkedIds.mapNotNull { users[it] }
        val settings =
            if (saved == null) {
                PostDraftSettingsResponse.fromLegacyDraft(draft, linked)
            } else {
                PostDraftSettingsResponse.from(saved, saved.coauthorIds.mapNotNull { users[it] })
            }

        return ResolvedDraftSettings(
            settings = settings,
            linkedCoauthors =
                linked.map { user ->
                    PostCoauthorResponse(user.id, user.name, user.profileImageUrl ?: userProfileImageResolver.defaultUserThumbnailUrl())
                },
        )
    }
}

data class ResolvedDraftSettings(
    val settings: PostDraftSettingsResponse,
    val linkedCoauthors: List<PostCoauthorResponse>,
)
