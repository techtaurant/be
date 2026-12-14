CREATE TYPE organization_invite_status AS ENUM ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELED', 'EXPIRED');

-- 조직이나 초대받은 사용자, 초대한 사용자가 삭제되면 초대도 함께 삭제한다.
CREATE TABLE organization_invites (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    invitee_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    inviter_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role organization_role NOT NULL,
    status organization_invite_status NOT NULL,
    expires_at_utc TIMESTAMPTZ NOT NULL,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL
);

-- 처리된 초대는 이력으로 남기고, 같은 조직·사용자에 대기 중인 초대만 하나로 제한한다.
CREATE UNIQUE INDEX uk_organization_invites_pending_organization_id_invitee_user_id
    ON organization_invites (organization_id, invitee_user_id)
    WHERE status = 'PENDING';

-- 받은 초대 목록은 초대받은 사용자로 찾고, 사용자 삭제 시 CASCADE도 같은 컬럼으로 초대를 찾는다.
-- 상태 값은 바인딩 변수로 전달되어 부분 인덱스가 선택되지 않을 수 있으므로 일반 인덱스로 둔다.
CREATE INDEX idx_organization_invites_invitee_user_id
    ON organization_invites (invitee_user_id);

COMMENT ON TABLE organization_invites IS '조직 초대';
COMMENT ON COLUMN organization_invites.invitee_user_id IS '초대받은 사용자';
COMMENT ON COLUMN organization_invites.inviter_user_id IS '초대한 관리자';
COMMENT ON COLUMN organization_invites.role IS '수락하면 받을 조직 역할(ADMIN, MEMBER)';
COMMENT ON COLUMN organization_invites.status IS '초대 상태(PENDING, ACCEPTED, DECLINED, CANCELED, EXPIRED)';
COMMENT ON COLUMN organization_invites.expires_at_utc IS '수락하지 않으면 만료되는 시각';
