-- 사용자나 조직이 삭제되면 팔로우도 함께 삭제한다.
CREATE TABLE organization_follows (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_organization_follows_organization_id_user_id UNIQUE (organization_id, user_id)
);

COMMENT ON TABLE organization_follows IS '조직 팔로우';
COMMENT ON COLUMN organization_follows.created_at_utc IS '팔로우한 시각';
