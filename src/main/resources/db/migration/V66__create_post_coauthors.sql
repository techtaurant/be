-- 글의 공동 저자를 저장한다. 글 작성자는 posts.author_id에 있으므로 여기에는 작성자 외에 지정한 사용자만 담는다.
-- 글이나 공동 저자인 사용자가 삭제되면 연결만 함께 삭제한다.
CREATE TABLE post_coauthors (
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at_utc TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (post_id, user_id)
);

-- 사용자가 공동 저자인 글 조회와 사용자 삭제 시 CASCADE 탐색에 쓴다.
CREATE INDEX idx_post_coauthors_user_id ON post_coauthors (user_id);

COMMENT ON TABLE post_coauthors IS '글의 공동 저자';
COMMENT ON COLUMN post_coauthors.user_id IS '공동 저자로 지정된 사용자';
COMMENT ON COLUMN post_coauthors.created_at_utc IS '공동 저자로 지정된 시각';
