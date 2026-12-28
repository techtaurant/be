-- 조직마다 비멤버의 가입 요청을 받을지 켜고 끌 수 있도록 설정 컬럼을 추가한다.
-- PostgreSQL 11부터 상수 기본값을 가진 NOT NULL 컬럼 추가는 기존 행을 다시 쓰지 않고 카탈로그만 바꾸므로,
-- ACCESS EXCLUSIVE 락은 카탈로그를 바꾸는 순간에만 잡힌다. 기존 조직은 기본값대로 가입 요청을 받는다.

-- ACCESS EXCLUSIVE 락을 바로 얻지 못하면 트래픽을 DDL 뒤에 세우지 않고 배포를 실패시킨다.
SET LOCAL lock_timeout = '5s';

ALTER TABLE organizations ADD COLUMN is_accepting_join_requests BOOLEAN NOT NULL DEFAULT TRUE;

COMMENT ON COLUMN organizations.is_accepting_join_requests IS '비멤버의 가입 요청을 받는지 여부';
