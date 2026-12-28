-- 개인 시리즈는 만든 사람에게 속하고, 조직 시리즈에는 조직 ID도 저장한다.
-- 만든 사용자나 소속 조직을 삭제하면 시리즈와 글 연결이 함께 삭제된다.
CREATE TABLE series (
    id UUID PRIMARY KEY,
    creator_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    organization_id UUID REFERENCES organizations(id) ON DELETE CASCADE,
    title VARCHAR(40) NOT NULL,
    description TEXT,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_series_creator_user_id ON series (creator_user_id);
CREATE INDEX idx_series_organization_id ON series (organization_id) WHERE organization_id IS NOT NULL;

COMMENT ON TABLE series IS '시리즈(글의 순서 있는 묶음)';
COMMENT ON COLUMN series.creator_user_id IS '시리즈를 만든 사용자';
COMMENT ON COLUMN series.organization_id IS '시리즈가 속한 조직(개인 시리즈면 NULL)';
COMMENT ON COLUMN series.description IS '시리즈 소개(없으면 NULL)';
