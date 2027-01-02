CREATE TABLE room_reply_notices (
    id UUID PRIMARY KEY,
    tag_id UUID NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    reply_message_id UUID NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_room_reply_notices_reply_message_id_tag_id UNIQUE (reply_message_id, tag_id)
);
CREATE INDEX idx_room_reply_notices_tag_id_created_at_utc
    ON room_reply_notices (tag_id, created_at_utc DESC, reply_message_id DESC);

COMMENT ON TABLE room_reply_notices IS '다른 방에서 달린 답글을 이 방의 대화에 알리는 행';
COMMENT ON COLUMN room_reply_notices.tag_id IS '알림 행을 보일 방';
COMMENT ON COLUMN room_reply_notices.created_at_utc IS '답글을 쓴 시각. 방 대화에서 메시지와 함께 이 시각으로 줄을 세운다';
