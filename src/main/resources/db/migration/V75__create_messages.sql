CREATE TYPE message_kind AS ENUM ('MESSAGE', 'POST', 'LINE', 'LINK', 'REPLY');

CREATE TABLE messages (
    id UUID PRIMARY KEY,
    kind message_kind NOT NULL,
    author_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    parent_message_id UUID REFERENCES messages(id) ON DELETE CASCADE,
    root_message_id UUID REFERENCES messages(id) ON DELETE CASCADE,
    post_id UUID REFERENCES posts(id) ON DELETE CASCADE,
    link_id UUID REFERENCES links(id) ON DELETE RESTRICT,
    content TEXT NOT NULL,
    continued_contents TEXT[] NOT NULL DEFAULT '{}',
    search_text TEXT NOT NULL,
    like_count BIGINT NOT NULL DEFAULT 0,
    reply_count BIGINT NOT NULL DEFAULT 0,
    repost_count BIGINT NOT NULL DEFAULT 0,
    view_count BIGINT NOT NULL DEFAULT 0,
    deleted_at_utc TIMESTAMPTZ,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_messages_kind_columns CHECK (
        CASE
            WHEN kind = 'REPLY' THEN num_nonnulls(parent_message_id, root_message_id) = 2
                AND post_id IS NULL
            WHEN kind IN ('POST', 'LINE') THEN post_id IS NOT NULL
                AND num_nonnulls(parent_message_id, root_message_id, link_id) = 0
            WHEN kind = 'LINK' THEN link_id IS NOT NULL
                AND num_nonnulls(parent_message_id, root_message_id, post_id) = 0
            ELSE num_nonnulls(parent_message_id, root_message_id, post_id, link_id) = 0
        END
    ),
    CONSTRAINT ck_messages_continued_contents
        CHECK (kind = 'MESSAGE' OR cardinality(continued_contents) = 0)
);

-- 홈 피드의 최신순. 맨 위 메시지만 담는다.
CREATE INDEX idx_messages_root_created_at_utc ON messages (created_at_utc DESC, id DESC)
    WHERE parent_message_id IS NULL AND deleted_at_utc IS NULL;

-- 사용자별 메시지와 답글
CREATE INDEX idx_messages_author_id_created_at_utc ON messages (author_id, created_at_utc DESC, id DESC);

-- 대화 하나의 답글, 부모를 지울 때의 CASCADE
CREATE INDEX idx_messages_root_message_id_created_at_utc ON messages (root_message_id, created_at_utc, id)
    WHERE root_message_id IS NOT NULL;
CREATE INDEX idx_messages_parent_message_id ON messages (parent_message_id)
    WHERE parent_message_id IS NOT NULL;

-- 글의 대표 메시지는 하나다. 글을 지울 때는 줄 댓글까지 찾는다.
CREATE UNIQUE INDEX uk_messages_post_id_representative ON messages (post_id) WHERE kind = 'POST';
CREATE INDEX idx_messages_post_id ON messages (post_id) WHERE post_id IS NOT NULL;

-- 링크 대화와 대화 수
CREATE INDEX idx_messages_link_id_created_at_utc ON messages (link_id, created_at_utc DESC, id DESC)
    WHERE link_id IS NOT NULL;

CREATE TABLE message_rooms (
    message_id UUID NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    tag_id UUID NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    position SMALLINT NOT NULL,
    created_at_utc TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (message_id, tag_id)
);
CREATE INDEX idx_message_rooms_tag_id_created_at_utc
    ON message_rooms (tag_id, created_at_utc DESC, message_id DESC);

CREATE TABLE message_like_log (
    id UUID PRIMARY KEY,
    message_id UUID NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    is_liked BOOLEAN NOT NULL,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_message_like_log_message_id_user_id UNIQUE (message_id, user_id)
);
CREATE INDEX idx_message_like_log_user_id ON message_like_log (user_id);

CREATE TABLE message_reposts (
    message_id UUID NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at_utc TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (message_id, user_id)
);
CREATE INDEX idx_message_reposts_user_id_created_at_utc
    ON message_reposts (user_id, created_at_utc DESC, message_id DESC);

CREATE TABLE message_mentions (
    message_id UUID NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    mentioned_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    mentioned_handle TEXT NOT NULL,
    created_at_utc TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (message_id, mentioned_user_id)
);
CREATE INDEX idx_message_mentions_mentioned_user_id ON message_mentions (mentioned_user_id);

COMMENT ON TABLE messages IS '방에 올라가는 메시지와 답글';
COMMENT ON COLUMN messages.kind IS 'MESSAGE 보통 메시지, POST 글의 대표 메시지, LINE 줄 댓글, LINK 링크 공유, REPLY 답글';
COMMENT ON COLUMN messages.root_message_id IS '답글이 달린 맨 위 메시지';
COMMENT ON COLUMN messages.post_id IS '대표 메시지와 줄 댓글이 속한 글';
COMMENT ON COLUMN messages.continued_contents IS '같은 사람이 이어 쓴 문단. 보통 메시지만 가진다';
COMMENT ON COLUMN messages.search_text IS '검색용으로 본문, 이어 쓴 문단, 줄 댓글이 인용한 줄을 이은 글자';
COMMENT ON COLUMN messages.reply_count IS '이 메시지 아래에 있는 지우지 않은 답글 전체의 수';
COMMENT ON COLUMN messages.view_count IS '대화를 연 횟수. 맨 위 메시지에만 센다';
COMMENT ON TABLE message_rooms IS '맨 위 메시지가 보이는 방. 답글은 행을 갖지 않는다';
COMMENT ON COLUMN message_rooms.position IS '고른 방의 순서. 0이 첫 방이다';
COMMENT ON COLUMN message_rooms.created_at_utc IS '메시지가 방에 올라온 시각';
COMMENT ON COLUMN message_mentions.mentioned_handle IS '메시지를 쓸 때의 아이디';
