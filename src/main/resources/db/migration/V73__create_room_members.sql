CREATE TABLE room_members (
    id UUID PRIMARY KEY,
    tag_id UUID NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    joined_at_utc TIMESTAMPTZ,
    is_muted BOOLEAN NOT NULL DEFAULT FALSE,
    last_read_at_utc TIMESTAMPTZ NOT NULL,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_room_members_tag_id_user_id UNIQUE (tag_id, user_id)
);
CREATE INDEX idx_room_members_user_id ON room_members (user_id) WHERE joined_at_utc IS NOT NULL;

COMMENT ON TABLE room_members IS '방 참여와 알림 끔, 읽은 위치';
COMMENT ON COLUMN room_members.joined_at_utc IS '참여한 시각. 비어 있으면 참여하지 않은 방이다(나갔거나 알림만 끔)';
COMMENT ON COLUMN room_members.last_read_at_utc IS '이 시각까지 올라온 메시지를 읽었다';
