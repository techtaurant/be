SET LOCAL lock_timeout = '5s';

ALTER TABLE links ADD COLUMN preview_attempt_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE links ADD COLUMN preview_attempted_at_utc TIMESTAMPTZ;

COMMENT ON COLUMN links.preview_attempt_count IS '링크 미리보기를 가져오려고 시도한 횟수';
COMMENT ON COLUMN links.preview_attempted_at_utc IS '링크 미리보기를 마지막으로 요청하기 시작한 시각';
