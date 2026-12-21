package com.techtaurant.mainserver.comment.application;

import com.techtaurant.mainserver.comment.dto.CommentViewerStateResponse;
import com.techtaurant.mainserver.comment.entity.Comment;
import com.techtaurant.mainserver.comment.entity.CommentLikeLog;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentLikeLogRepository;
import com.techtaurant.mainserver.comment.infrastructure.out.CommentRepositoryCustom;
import com.techtaurant.mainserver.common.enums.LikeStatus;
import com.techtaurant.mainserver.user.application.UserBanService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class CommentViewerStateReadService {
    private final CommentRepositoryCustom commentRepository;
    private final CommentLikeLogRepository commentLikeLogRepository;
    private final UserBanService userBanService;

    public List<CommentViewerStateResponse> getCommentViewerStates(UUID userId, List<UUID> commentIds) {
        List<UUID> normalizedCommentIds = new ArrayList<>(new LinkedHashSet<>(commentIds));
        if (normalizedCommentIds.isEmpty()) {
            return Collections.emptyList();
        }

        Map<UUID, Comment> commentById = new LinkedHashMap<>();
        for (Comment comment : commentRepository.findCommentsByIdsIncludingDeleted(normalizedCommentIds)) {
            commentById.put(Objects.requireNonNull(comment.getId()), comment);
        }
        List<UUID> loadedCommentIds =
                normalizedCommentIds.stream().filter(commentById::containsKey).toList();
        Map<UUID, LikeStatus> likeStatusByCommentId = new LinkedHashMap<>();
        for (CommentLikeLog likeLog : commentLikeLogRepository.findByCommentIdInAndUserId(loadedCommentIds, userId)) {
            likeStatusByCommentId.put(
                    Objects.requireNonNull(likeLog.getComment().getId()), toLikeStatus(likeLog));
        }
        Set<UUID> bannedUserIds = userBanService.getBannedUserIds(userId);

        List<CommentViewerStateResponse> viewerStates = new ArrayList<>();
        for (UUID commentId : loadedCommentIds) {
            Comment comment = commentById.get(commentId);
            if (comment == null) {
                continue;
            }
            LikeStatus likeStatus = likeStatusByCommentId.get(commentId);
            if (likeStatus == null) {
                likeStatus = LikeStatus.NONE;
            }
            UUID authorId = comment.getAuthor().getId();
            viewerStates.add(CommentViewerStateResponse.builder()
                    .commentId(commentId)
                    .likeStatus(likeStatus)
                    .isBanned(authorId != null && bannedUserIds.contains(authorId))
                    .build());
        }
        return viewerStates;
    }

    private LikeStatus toLikeStatus(CommentLikeLog likeLog) {
        if (likeLog.getIsLiked()) {
            return LikeStatus.LIKE;
        } else {
            return LikeStatus.DISLIKE;
        }
    }
}
