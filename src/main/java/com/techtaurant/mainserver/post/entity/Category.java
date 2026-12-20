package com.techtaurant.mainserver.post.entity;

import com.techtaurant.mainserver.common.base.EntityBase;
import com.techtaurant.mainserver.user.entity.User;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;

/**
 * 계층형 카테고리 엔티티
 * 최대 5단계 depth까지 지원하며, 경로 기반으로 카테고리를 관리합니다.
 * 각 유저별로 동일한 path를 가질 수 없습니다.
 */
@Getter
@Setter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Category extends EntityBase {
    /** 카테고리 소유자 */
    @NonNull
    private User user;

    /** 카테고리 이름 (예: "spring") */
    @NonNull
    private String name;

    /** 전체 경로 (예: "java/spring/deepdive") */
    @NonNull
    private String path;

    /** 현재 depth (1~5) */
    private int depth;

    /** 부모 카테고리 (nullable) */
    private Category parent;

    @Builder.Default
    @NonNull
    private List<Category> children = new ArrayList<>();
}
