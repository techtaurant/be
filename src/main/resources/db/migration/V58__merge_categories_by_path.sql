-- 카테고리는 글이 놓이는 경로만 나타내고, 누구의 카테고리인지는 글의 author_id·organization_id로 정한다.
-- 그래서 사용자마다 따로 있던 같은 경로의 행을 가장 먼저 만든 행 하나로 합치고 path를 유니크하게 바꾼다.
-- 합치는 도중 새 행이나 새 참조가 끼어들면 유니크 제약이 실패하거나 글의 카테고리가 사라지므로 전부 한 트랜잭션에서 처리한다.

-- 락을 바로 얻지 못하면 트래픽을 DDL 뒤에 세우지 않고 배포를 실패시킨다.
SET LOCAL lock_timeout = '5s';

-- EXCLUSIVE는 조회는 허용하고, 카테고리 쓰기와 글 저장의 외래 키 검사(FOR KEY SHARE)는 커밋까지 기다리게 한다.
LOCK TABLE categories IN EXCLUSIVE MODE;

CREATE TEMPORARY TABLE merged_categories ON COMMIT DROP AS
SELECT id AS duplicate_id, kept_id
FROM (
    SELECT id, first_value(id) OVER (PARTITION BY path ORDER BY created_at, id) AS kept_id
    FROM categories
) ranked_categories
WHERE id <> kept_id;

UPDATE posts
SET category_id = merged_categories.kept_id
FROM merged_categories
WHERE posts.category_id = merged_categories.duplicate_id;

-- parent_id는 ON DELETE CASCADE라 중복 행을 지우기 전에 남길 자식의 부모부터 옮긴다.
UPDATE categories
SET parent_id = merged_categories.kept_id
FROM merged_categories
WHERE categories.parent_id = merged_categories.duplicate_id;

DELETE FROM categories
USING merged_categories
WHERE categories.id = merged_categories.duplicate_id;

-- 여러 사용자의 글이 한 행을 함께 쓰므로, 사용자가 지워질 때 카테고리까지 지우는 외래 키를 없앤다.
-- user_id 컬럼은 이전 버전 서버가 배포 중에 쓰므로 NULL만 허용하고, 배포가 끝난 뒤 별도 마이그레이션으로 지운다.
ALTER TABLE categories DROP CONSTRAINT categories_user_id_fkey;
ALTER TABLE categories ALTER COLUMN user_id DROP NOT NULL;

-- 유니크 제약의 인덱스가 같은 컬럼의 일반 인덱스를 대신한다.
ALTER TABLE categories ADD CONSTRAINT uk_categories_path UNIQUE (path);
DROP INDEX idx_categories_path;

COMMENT ON COLUMN categories.user_id IS '더는 쓰지 않는다. 배포가 끝난 뒤 지운다.';
