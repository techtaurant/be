-- flyway:executeInTransaction=false
-- 조직 카테고리끼리만 경로가 겹치지 않으면 되므로 organization_id가 있는 행만 담는 부분 유니크 인덱스로 만든다.
-- 조직 카테고리 조회의 organization_id 조건도 이 인덱스를 쓴다.
-- 운영 중인 테이블이라 쓰기를 막지 않도록 CONCURRENTLY로 만들고, 트랜잭션 밖에서 실행해야 하므로 마이그레이션을 따로 둔다.
-- CONCURRENTLY 실패 시 invalid 인덱스가 남을 수 있어 이름 충돌을 숨기는 IF NOT EXISTS를 쓰지 않는다.
CREATE UNIQUE INDEX CONCURRENTLY uk_categories_organization_id_path
    ON categories (organization_id, path)
    WHERE organization_id IS NOT NULL;
