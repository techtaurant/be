-- VARCHAR로 저장하던 상태·유형 컬럼을 attachment·notification과 같은 PostgreSQL 네이티브 ENUM으로 전환한다.
-- 기존 값 중 ENUM 멤버에 없는 값이 있으면 USING 캐스팅이 실패해 마이그레이션 전체가 롤백된다.
CREATE TYPE user_role AS ENUM ('USER', 'ADMIN', 'COMPANY');
CREATE TYPE user_provider AS ENUM ('GOOGLE', 'DEV_LOCAL', 'SYSTEM');
CREATE TYPE post_status AS ENUM ('DRAFT', 'PUBLISHED', 'PRIVATE');
CREATE TYPE link_crawl_run_trigger_type AS ENUM ('CREATED', 'SCHEDULED', 'MANUAL');
CREATE TYPE link_crawl_run_status AS ENUM ('COMPLETED', 'UNRESOLVED', 'RESOLVED', 'CARRIED_OVER', 'FAILED');

ALTER TABLE users
    ALTER COLUMN role TYPE user_role USING role::user_role,
    ALTER COLUMN provider TYPE user_provider USING provider::user_provider;

-- VARCHAR 기본값은 ENUM으로 자동 변환되지 않으므로 기본값을 내렸다가 같은 값으로 다시 건다.
ALTER TABLE posts
    ALTER COLUMN status DROP DEFAULT,
    ALTER COLUMN status TYPE post_status USING status::post_status,
    ALTER COLUMN status SET DEFAULT 'PUBLISHED';

ALTER TABLE link_crawl_runs
    ALTER COLUMN trigger_type TYPE link_crawl_run_trigger_type USING trigger_type::link_crawl_run_trigger_type,
    ALTER COLUMN status TYPE link_crawl_run_status USING status::link_crawl_run_status;
