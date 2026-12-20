package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.post.dto.PostViewerStateResponse;
import com.techtaurant.mainserver.post.entity.Post;
import com.techtaurant.mainserver.post.entity.PostLikeLog;
import com.techtaurant.mainserver.post.entity.PostReadLog;
import com.techtaurant.mainserver.post.infrastructure.out.PostLikeLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostReadLogRepository;
import com.techtaurant.mainserver.post.infrastructure.out.PostRepository;
import com.techtaurant.mainserver.user.application.UserBanService;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PostViewerStateReadService {
    private final PostRepository postRepository;
    private final PostReadLogRepository postReadLogRepository;
    private final PostLikeLogRepository postLikeLogRepository;
    private final UserBanService userBanService;

    public List<PostViewerStateResponse> getPostViewerStates(UUID userId, List<UUID> postIds) {
        List<Post> posts = getPublishedPostsByIds(postIds);

        return getPostViewerStatesForPosts(userId, posts);
    }

    public List<PostViewerStateResponse> getPostViewerStatesForPosts(UUID userId, List<Post> posts) {
        List<UUID> loadedPostIds =
                posts.stream().map(Post::getId).filter(Objects::nonNull).toList();
        if (loadedPostIds.isEmpty()) {
            return Collections.emptyList();
        }

        Set<UUID> readPostIds = postReadLogRepository.findByUserIdAndPostIdIn(userId, loadedPostIds).stream()
                .map(PostReadLog::getPostId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<UUID, LikeStatus> likeStatusByPostId = new LinkedHashMap<>();
        for (PostLikeLog likeLog : postLikeLogRepository.findByUserIdAndPostIdIn(userId, loadedPostIds)) {
            likeStatusByPostId.put(Objects.requireNonNull(likeLog.getPost().getId()), toLikeStatus(likeLog));
        }
        Set<UUID> bannedUserIds = userBanService.getBannedUserIds(userId);

        return posts.stream()
                .map(post -> {
                    UUID postId = Objects.requireNonNull(post.getId());
                    LikeStatus likeStatus = likeStatusByPostId.get(postId);
                    UUID authorId = post.getAuthor().getId();
                    return PostViewerStateResponse.builder()
                            .postId(postId)
                            .isRead(readPostIds.contains(postId))
                            .likeStatus(likeStatus == null ? LikeStatus.NONE : likeStatus)
                            .isBanned(authorId != null && bannedUserIds.contains(authorId))
                            .build();
                })
                .toList();
    }

    private List<Post> getPublishedPostsByIds(List<UUID> postIds) {
        List<UUID> normalizedPostIds = postIds.stream().distinct().toList();
        if (normalizedPostIds.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, Post> postById = new LinkedHashMap<>();
        for (Post post : postRepository.findPublishedPostsByIdIn(normalizedPostIds)) {
            postById.put(Objects.requireNonNull(post.getId()), post);
        }

        return normalizedPostIds.stream()
                .map(postById::get)
                .filter(Objects::nonNull)
                .toList();
    }

    private LikeStatus toLikeStatus(PostLikeLog likeLog) {
        if (likeLog.getIsLiked()) {
            return LikeStatus.LIKE;
        } else {
            return LikeStatus.DISLIKE;
        }
    }
}
