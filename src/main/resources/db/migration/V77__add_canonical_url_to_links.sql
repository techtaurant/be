SET LOCAL lock_timeout = '5s';
ALTER TABLE links ADD COLUMN canonical_url VARCHAR(2048);
COMMENT ON COLUMN links.canonical_url IS '같은 링크인지 비교하는 정규화한 주소. 늘 https://로 시작한다';
