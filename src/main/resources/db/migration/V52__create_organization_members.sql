-- 사용자나 조직이 삭제되면 멤버십도 함께 삭제한다. 마지막 관리자가 삭제되면 관리자 없는 조직이 남을 수 있다.
CREATE TABLE organization_members (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_organization_members_organization_id_user_id UNIQUE (organization_id, user_id),
    CONSTRAINT chk_organization_members_role CHECK (role IN ('ADMIN', 'MEMBER'))
);

COMMENT ON TABLE organization_members IS '조직 멤버';
COMMENT ON COLUMN organization_members.role IS '조직 안의 역할(ADMIN, MEMBER)';
COMMENT ON COLUMN organization_members.created_at_utc IS '조직에 가입한 시각';
