package com.techtaurant.mainserver.common.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtaurant.mainserver.comment.dto.CommentCursor;
import com.techtaurant.mainserver.comment.enums.CommentSortType;
import com.techtaurant.mainserver.link.dto.LinkCursor;
import com.techtaurant.mainserver.link.enums.LinkSortType;
import com.techtaurant.mainserver.notification.dto.NotificationCursor;
import com.techtaurant.mainserver.post.dto.PostCursor;
import com.techtaurant.mainserver.post.entity.PostSortType;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("UTC Instant cursor 인코딩 테스트")
class TemporalCursorEncodingTest {
    @Test
    @DisplayName("게시물 커서는 ISO-8601 UTC Instant를 보존하고 legacy epoch millis 커서도 읽는다")
    void postCursor_preservesUtcInstantAndSupportsLegacyEpochMillis() {
        UUID id = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-03-01T23:59:59.123456Z");
        PostCursor cursor = PostCursor.builder()
                .sortValue(42)
                .createdAt(createdAt)
                .id(id)
                .sortType(PostSortType.COMMENT)
                .build();

        PostCursor decoded = PostCursor.decode(cursor.encode());
        PostCursor legacyDecoded = PostCursor.decode(
                base64Url(PostSortType.COMMENT.name() + ":42:" + createdAt.toEpochMilli() + ":" + id));

        assertThat(decoded).isEqualTo(cursor);
        assertThat(legacyDecoded)
                .isEqualTo(cursor.toBuilder()
                        .createdAt(Instant.ofEpochMilli(createdAt.toEpochMilli()))
                        .build());
    }

    @Test
    @DisplayName("댓글 커서는 ISO-8601 UTC Instant를 보존하고 legacy epoch millis 커서도 읽는다")
    void commentCursor_preservesUtcInstantAndSupportsLegacyEpochMillis() {
        UUID id = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-04-02T01:02:03.456Z");
        CommentCursor cursor = CommentCursor.builder()
                .sortValue(7)
                .createdAt(createdAt)
                .id(id)
                .sortType(CommentSortType.LIKE)
                .build();

        CommentCursor decoded = CommentCursor.decode(cursor.encode());
        CommentCursor legacyDecoded = CommentCursor.decode(
                base64Url(CommentSortType.LIKE.name() + ":7:" + createdAt.toEpochMilli() + ":" + id));

        assertThat(decoded).isEqualTo(cursor);
        assertThat(legacyDecoded)
                .isEqualTo(cursor.toBuilder()
                        .createdAt(Instant.ofEpochMilli(createdAt.toEpochMilli()))
                        .build());
    }

    @Test
    @DisplayName("알림 커서는 ISO-8601 UTC Instant를 보존하고 legacy epoch millis 커서도 읽는다")
    void notificationCursor_preservesUtcInstantAndSupportsLegacyEpochMillis() {
        UUID id = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-05-03T04:05:06.789Z");
        NotificationCursor cursor =
                NotificationCursor.builder().createdAt(createdAt).id(id).build();

        NotificationCursor decoded = NotificationCursor.decode(cursor.encode());
        NotificationCursor legacyDecoded = NotificationCursor.decode(base64Url(createdAt.toEpochMilli() + ":" + id));

        assertThat(decoded).isEqualTo(cursor);
        assertThat(legacyDecoded)
                .isEqualTo(cursor.toBuilder()
                        .createdAt(Instant.ofEpochMilli(createdAt.toEpochMilli()))
                        .build());
    }

    @Test
    @DisplayName("링크 커서는 정렬 타입과 생성일 UTC Instant를 보존한다")
    void linkCursor_preservesSortTypeAndCreatedInstant() {
        UUID id = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-06-04T07:08:09.123Z");
        LinkCursor cursor = LinkCursor.builder()
                .sortType(LinkSortType.PUBLISHED)
                .sortValue(0)
                .sortInstant(createdAt)
                .id(id)
                .build();

        LinkCursor decoded = LinkCursor.decode(cursor.encode());

        assertThat(decoded).isEqualTo(cursor);
    }

    @Test
    @DisplayName("링크 커서는 생성일이 없는 커서를 거부한다")
    void linkCursor_rejectsNullCreatedInstant() {
        UUID id = UUID.randomUUID();
        String raw = base64Url(LinkSortType.PUBLISHED.name() + "|0|null|" + id);

        LinkCursor decoded = LinkCursor.decode(raw);

        assertThat(decoded).isNull();
    }

    @Test
    @DisplayName("링크 좋아요/저장 커서는 집계 합과 createdAt을 보존한다")
    void linkCursor_preservesAggregatedSortValueAndCreatedAt() {
        UUID id = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-05-03T04:05:06.789Z");
        LinkCursor cursor = LinkCursor.builder()
                .sortType(LinkSortType.LIKE)
                .sortValue(42)
                .sortInstant(createdAt)
                .id(id)
                .build();

        LinkCursor decoded = LinkCursor.decode(cursor.encode());

        assertThat(decoded).isEqualTo(cursor);
    }

    private String base64Url(String raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }
}
