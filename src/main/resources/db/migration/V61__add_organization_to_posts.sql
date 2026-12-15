-- 멤버가 조직에 글을 쓸 수 있도록 게시물에 발행 대상 조직을 담는 컬럼을 추가한다.
-- posts는 운영 중인 큰 테이블이라 이 마이그레이션은 기존 행을 다시 쓰지 않는 메타데이터 변경만 담는다.
-- NULL 허용 컬럼 추가는 테이블을 다시 쓰지 않고, FK는 NOT VALID로 추가해 기존 행 검사를 V62로, 인덱스를 V63으로 미룬다.

-- ACCESS EXCLUSIVE 락을 바로 얻지 못하면 트래픽을 DDL 뒤에 세우지 않고 배포를 실패시킨다.
SET LOCAL lock_timeout = '5s';

-- 조직이 삭제되면 조직 카테고리와 같은 방식으로 조직 글도 함께 삭제한다.
ALTER TABLE posts ADD COLUMN organization_id UUID;
ALTER TABLE posts
    ADD CONSTRAINT fk_posts_organization_id
        FOREIGN KEY (organization_id) REFERENCES organizations(id) ON DELETE CASCADE NOT VALID;

COMMENT ON COLUMN posts.organization_id IS '글을 발행한 조직(개인 글이면 NULL)';
