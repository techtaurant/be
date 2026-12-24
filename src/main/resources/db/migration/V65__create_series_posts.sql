-- 시리즈에 담긴 글과 그 순서를 저장한다. 한 글은 여러 시리즈에 담길 수 있다.
-- 글이나 시리즈가 삭제되면 연결만 함께 삭제하고, 상대편 글·시리즈는 남는다.
-- 순서는 LexoRank 문자열이라 바꾼 글의 rank만 고치면 되고, 같은 rank가 겹쳐도 허용해 글 ID 순으로 정렬한다.
-- 문자열 순서가 LexoRank 순서와 같도록 바이트 순서로 비교하는 "C" 정렬 규칙을 쓴다.
CREATE TABLE series_posts (
    series_id UUID NOT NULL REFERENCES series(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    rank VARCHAR(255) COLLATE "C" NOT NULL,
    PRIMARY KEY (series_id, post_id)
);

-- 글이 담긴 시리즈 조회와 글 삭제 시 CASCADE 탐색에 쓴다.
CREATE INDEX idx_series_posts_post_id ON series_posts (post_id);

COMMENT ON TABLE series_posts IS '시리즈에 담긴 글과 순서';
COMMENT ON COLUMN series_posts.rank IS '시리즈 안 글 순서(LexoRank, 작을수록 앞. 같으면 글 ID 순)';
