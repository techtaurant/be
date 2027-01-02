SET LOCAL lock_timeout = '5s';

ALTER TABLE users
    ADD COLUMN handle VARCHAR(30),
    ADD COLUMN bio VARCHAR(160);

-- 컬럼을 더하면서 함수 기본값을 함께 주면 테이블 전체를 다시 쓴다. 그래서 기본값은 따로 건다.
ALTER TABLE users
    ALTER COLUMN handle SET DEFAULT 'user-' || substr(replace(gen_random_uuid()::text, '-', ''), 1, 12);

ALTER TABLE users
    ADD CONSTRAINT ck_users_handle_format
    CHECK (handle ~ '^[a-z0-9][a-z0-9._-]{1,28}[a-z0-9_-]$') NOT VALID;

COMMENT ON COLUMN users.handle IS '골뱅이표로 부르는 아이디. 소문자만 저장하고, 값을 주지 않으면 user-로 시작하는 임의 아이디를 받는다';
COMMENT ON COLUMN users.bio IS '프로필 소개. 비어 있으면 NULL';
