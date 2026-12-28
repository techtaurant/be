CREATE TYPE organization_join_request_status AS ENUM ('PENDING', 'APPROVED', 'REJECTED', 'CANCELED', 'EXPIRED');

-- 조직이나 요청한 사용자가 삭제되면 가입 요청도 함께 삭제한다.
-- 요청을 처리한 관리자가 삭제되어도 처리 이력은 남기고 처리한 사람만 비운다.
CREATE TABLE organization_join_requests (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    requester_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    resolver_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    message VARCHAR(200),
    status organization_join_request_status NOT NULL,
    resolved_at_utc TIMESTAMPTZ,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL
);

-- 처리된 요청은 이력으로 남기고, 같은 조직·사용자에 대기 중인 요청만 하나로 제한한다.
-- 초대의 이름 형식(uk_<테이블>_pending_<컬럼>)을 따르면 PostgreSQL 이름 길이 63자를 넘어 잘리므로 pending을 뺀다.
CREATE UNIQUE INDEX uk_organization_join_requests_organization_id_requester_user_id
    ON organization_join_requests (organization_id, requester_user_id)
    WHERE status = 'PENDING';

-- 관리자가 보는 대기 요청 목록은 조직으로 찾고, 조직 삭제 시 CASCADE도 같은 컬럼으로 요청을 찾는다.
-- 상태 값은 바인딩 변수로 전달되어 부분 인덱스가 선택되지 않을 수 있으므로 일반 인덱스로 둔다.
CREATE INDEX idx_organization_join_requests_organization_id
    ON organization_join_requests (organization_id);

-- 보는 사람의 가입 요청 상태와 요청 취소는 요청한 사용자로 찾고, 사용자 삭제 시 CASCADE도 같은 컬럼으로 요청을 찾는다.
-- 상태 값은 바인딩 변수로 전달되어 부분 인덱스가 선택되지 않을 수 있으므로 일반 인덱스로 둔다.
CREATE INDEX idx_organization_join_requests_requester_user_id
    ON organization_join_requests (requester_user_id);

COMMENT ON TABLE organization_join_requests IS '조직 가입 요청';
COMMENT ON COLUMN organization_join_requests.requester_user_id IS '가입을 요청한 사용자';
COMMENT ON COLUMN organization_join_requests.resolver_user_id IS '요청을 승인하거나 거절한 관리자(처리 전이거나 관리자가 삭제되면 NULL)';
COMMENT ON COLUMN organization_join_requests.message IS '요청할 때 남긴 메시지(없으면 NULL)';
COMMENT ON COLUMN organization_join_requests.status IS '요청 상태(PENDING, APPROVED, REJECTED, CANCELED, EXPIRED)';
COMMENT ON COLUMN organization_join_requests.resolved_at_utc IS '요청이 승인·거절된 시각(처리 전이면 NULL)';
