-- CONCURRENTLY가 실패하면 invalid 인덱스가 남을 수 있어 이름 충돌을 숨기는 IF NOT EXISTS를 쓰지 않는다.
CREATE INDEX CONCURRENTLY idx_organization_follows_user_id
    ON organization_follows (user_id);
