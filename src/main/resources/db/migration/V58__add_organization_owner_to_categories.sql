-- 조직도 사용자처럼 계층형 카테고리를 갖도록 카테고리 소유자를 사용자 또는 조직 중 하나로 넓힌다.
-- 이 마이그레이션은 기존 행을 다시 쓰지 않는 메타데이터 변경만 담는다.
-- NULL 허용 컬럼 추가와 NOT NULL 해제는 테이블을 다시 쓰지 않고, 제약은 NOT VALID로 추가해 기존 행 검사를 V59로, 조직 경로 유니크 인덱스를 V60으로 미룬다.
-- 그래서 ACCESS EXCLUSIVE 락은 카탈로그를 바꾸는 순간에만 잡힌다.

-- ACCESS EXCLUSIVE 락을 바로 얻지 못하면 트래픽을 DDL 뒤에 세우지 않고 배포를 실패시킨다.
SET LOCAL lock_timeout = '5s';

-- 조직이 삭제되면 사용자 카테고리와 같은 방식으로 조직 카테고리도 함께 삭제한다.
ALTER TABLE categories ADD COLUMN organization_id UUID;
ALTER TABLE categories
    ADD CONSTRAINT fk_categories_organization_id
        FOREIGN KEY (organization_id) REFERENCES organizations(id) ON DELETE CASCADE NOT VALID;

-- 기존 사용자 카테고리의 UNIQUE (user_id, path) 제약은 그대로 둔다. user_id가 NULL인 조직 카테고리는 이 제약에 걸리지 않는다.
ALTER TABLE categories ALTER COLUMN user_id DROP NOT NULL;
ALTER TABLE categories
    ADD CONSTRAINT ck_categories_single_owner
        CHECK (num_nonnulls(user_id, organization_id) = 1) NOT VALID;

COMMENT ON COLUMN categories.user_id IS '카테고리를 가진 사용자(조직 카테고리면 NULL)';
COMMENT ON COLUMN categories.organization_id IS '카테고리를 가진 조직(사용자 카테고리면 NULL)';
