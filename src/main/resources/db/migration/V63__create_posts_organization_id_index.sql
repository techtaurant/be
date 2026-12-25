-- flyway:executeInTransaction=false
-- 조직 글만 담는 부분 인덱스로 조직 글 조회와 조직 삭제 시 CASCADE 대상 탐색에 쓴다. 개인 글은 담지 않아 인덱스가 작다.
-- 운영 중인 테이블이라 쓰기를 막지 않도록 CONCURRENTLY로 만들고, 트랜잭션 밖에서 실행해야 하므로 마이그레이션을 따로 둔다.
-- CONCURRENTLY 실패 시 invalid 인덱스가 남을 수 있어 이름 충돌을 숨기는 IF NOT EXISTS를 쓰지 않는다.
CREATE INDEX CONCURRENTLY idx_posts_organization_id
    ON posts (organization_id)
    WHERE organization_id IS NOT NULL;
