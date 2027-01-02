-- 새 값은 같은 트랜잭션 안에서 쓸 수 없으므로(PostgreSQL 제약) 이 마이그레이션에서는 값만 추가하고 사용하지 않는다.
ALTER TYPE notification_target_type ADD VALUE IF NOT EXISTS 'MESSAGE';

ALTER TYPE notification_target_type ADD VALUE IF NOT EXISTS 'ORGANIZATION_INVITE';

ALTER TYPE notification_target_type ADD VALUE IF NOT EXISTS 'ORGANIZATION_JOIN_REQUEST';

ALTER TYPE notification_target_type ADD VALUE IF NOT EXISTS 'REVIEW_DRAFT';
