package com.techtaurant.mainserver.post.application

import com.techtaurant.mainserver.post.dto.PostCoauthorResponse
import com.techtaurant.mainserver.post.entity.Post
import com.techtaurant.mainserver.post.infrastructure.out.PostCoauthorRepository
import com.techtaurant.mainserver.user.application.UserProfileImageResolver
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * 게시물 응답에 붙일 공동 저자 목록을 글 ID별로 모아 조회합니다.
 *
 * 목록의 글마다 공동 저자를 따로 읽지 않도록 글들의 공동 저자 연결, 사용자, 프로필 이미지를 각각 한 번에 읽습니다.
 * 공동 저자가 있는 글이 없으면 사용자와 프로필 이미지는 조회하지 않고, 결과에서 공동 저자가 없는 글은 빠집니다.
 */
@Component
class PostCoauthorResolver(
    private val postCoauthorRepository: PostCoauthorRepository,
    private val userRepository: UserRepository,
    private val userProfileImageResolver: UserProfileImageResolver,
) {
    fun resolve(posts: List<Post>): Map<UUID, List<PostCoauthorResponse>> {
        val coauthorIdsByPostId = postCoauthorRepository.findCoauthorIdsByPostIds(posts.map { it.id!! })
        if (coauthorIdsByPostId.isEmpty()) {
            return emptyMap()
        }

        val coauthorById = userRepository.findAllById(coauthorIdsByPostId.values.flatten().toSet()).associateBy { it.id!! }
        val profileImageUrlByUserId = userProfileImageResolver.resolve(coauthorById.values.toList())

        return coauthorIdsByPostId.mapValues { (_, coauthorIds) ->
            coauthorIds.mapNotNull { coauthorById[it] }.map { coauthor ->
                PostCoauthorResponse.from(coauthor, profileImageUrlByUserId.getValue(coauthor.id!!))
            }
        }
    }
}
