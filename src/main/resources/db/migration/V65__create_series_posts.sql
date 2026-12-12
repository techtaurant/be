-- 시리즈에 담긴 글과 그 순서를 저장한다. 한 글은 여러 시리즈에 담길 수 있다.
-- 글이나 시리즈가 삭제되면 연결만 함께 삭제하고, 상대편 글·시리즈는 남는다.
-- 순서 유니크 제약은 DEFERRABLE이라 한 UPDATE 문으로 순서를 맞바꿔도 문장이 끝난 뒤에만 중복을 검사한다.
CREATE TABLE series_posts (
    series_id UUID NOT NULL REFERENCES series(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    position INT NOT NULL,
    PRIMARY KEY (series_id, post_id),
    CONSTRAINT uk_series_posts_series_id_position UNIQUE (series_id, position) DEFERRABLE
);

-- 글이 담긴 시리즈 조회와 글 삭제 시 CASCADE 탐색에 쓴다.
CREATE INDEX idx_series_posts_post_id ON series_posts (post_id);

COMMENT ON TABLE series_posts IS '시리즈에 담긴 글과 순서';
COMMENT ON COLUMN series_posts.position IS '시리즈 안 글 순서(0부터, 작을수록 앞)';
