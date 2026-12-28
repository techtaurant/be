CREATE TABLE deleted_posts (
    post_id UUID PRIMARY KEY,
    deleted_at_utc TIMESTAMPTZ NOT NULL
);

COMMENT ON TABLE deleted_posts IS '공개된 채로 지운 글의 id. 지운 글과 없는 글을 다르게 응답하는 데 쓴다';
