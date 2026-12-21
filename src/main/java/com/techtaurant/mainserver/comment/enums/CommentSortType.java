package com.techtaurant.mainserver.comment.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 댓글 정렬 타입
 */
@Getter
@RequiredArgsConstructor
public enum CommentSortType {
    LATEST("createdAt"),
    LIKE("likeCount"),
    REPLY("replyCount"),
    ;

    /** 정렬 기준 필드명 */
    private final String field;

    public static CommentSortType fromString(String value) {
        for (CommentSortType sortType : values()) {
            if (sortType.name().equalsIgnoreCase(value)) {
                return sortType;
            }
        }
        return LATEST;
    }
}
