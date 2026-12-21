package com.techtaurant.mainserver.post.application;

import com.techtaurant.mainserver.post.enums.PostStatusEnum;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NonNull;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

abstract sealed class PostVisibilityScope
        permits PostVisibilityScope.AllVisible, PostVisibilityScope.OwnVisible, PostVisibilityScope.AuthorPublic {
    public abstract UUID getAuthorId();

    public abstract List<PostStatusEnum> getStatuses();

    public abstract UUID getVisibleToUserId();

    public abstract UUID getViewerId();

    public abstract boolean getAppliesCategoryFilter();

    public UUID categoryIdOrNull(UUID categoryId) {
        return getAppliesCategoryFilter() ? categoryId : null;
    }

    // 아래 세 하위 타입에 똑같이 적용한 내용이다. Kotlin에서 생성자 밖 본문에 선언된 override 프로퍼티는
    // equals·hashCode·toString에 들어가지 않았다. 그 범위를 유지하려고 본문 프로퍼티는 필드로 두지 않고,
    // 생성자 값이나 상수를 돌려주는 getter로 옮겼다.
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    @EqualsAndHashCode(callSuper = false)
    public static final class AllVisible extends PostVisibilityScope {
        @Getter(AccessLevel.NONE)
        UUID currentUserId;

        @Override
        public UUID getAuthorId() {
            return null;
        }

        @Override
        public List<PostStatusEnum> getStatuses() {
            return null;
        }

        @Override
        public UUID getVisibleToUserId() {
            return currentUserId;
        }

        @Override
        public UUID getViewerId() {
            return currentUserId;
        }

        @Override
        public boolean getAppliesCategoryFilter() {
            return false;
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    @EqualsAndHashCode(callSuper = false)
    public static final class OwnVisible extends PostVisibilityScope {
        @Getter(AccessLevel.NONE)
        @NonNull
        UUID userId;

        @Override
        public UUID getAuthorId() {
            return userId;
        }

        @Override
        public List<PostStatusEnum> getStatuses() {
            return List.of(PostStatusEnum.PUBLISHED, PostStatusEnum.PRIVATE);
        }

        @Override
        public UUID getVisibleToUserId() {
            return null;
        }

        @Override
        public UUID getViewerId() {
            return userId;
        }

        @Override
        public boolean getAppliesCategoryFilter() {
            return true;
        }
    }

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @AllArgsConstructor(access = AccessLevel.PRIVATE)
    @EqualsAndHashCode(callSuper = false)
    public static final class AuthorPublic extends PostVisibilityScope {
        @NonNull
        UUID authorId;

        UUID viewerId;

        @Override
        public List<PostStatusEnum> getStatuses() {
            return List.of(PostStatusEnum.PUBLISHED);
        }

        @Override
        public UUID getVisibleToUserId() {
            return null;
        }

        @Override
        public boolean getAppliesCategoryFilter() {
            return true;
        }
    }

    public static PostVisibilityScope from(UUID currentUserId, UUID authorId) {
        if (authorId == null) {
            return AllVisible.builder().currentUserId(currentUserId).build();
        } else if (Objects.equals(currentUserId, authorId)) {
            return OwnVisible.builder().userId(authorId).build();
        } else {
            return AuthorPublic.builder()
                    .authorId(authorId)
                    .viewerId(currentUserId)
                    .build();
        }
    }
}
