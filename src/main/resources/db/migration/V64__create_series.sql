-- 시리즈의 주인은 사용자 또는 조직 중 하나다. 만든 사람은 조직 시리즈의 수정·삭제 권한을 판정하려고 따로 기록한다.
-- 주인인 사용자나 조직, 만든 사람이 삭제되면 시리즈도 함께 삭제한다. 시리즈에 담긴 글은 시리즈와 별개로 남는다.
CREATE TABLE series (
    id UUID PRIMARY KEY,
    owner_user_id UUID REFERENCES users(id) ON DELETE CASCADE,
    owner_organization_id UUID REFERENCES organizations(id) ON DELETE CASCADE,
    creator_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title VARCHAR(40) NOT NULL,
    description TEXT,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_series_single_owner CHECK (num_nonnulls(owner_user_id, owner_organization_id) = 1)
);

-- 사용자·조직별 시리즈 목록 조회와 주인·만든 사람 삭제 시 CASCADE 탐색에 쓴다.
CREATE INDEX idx_series_owner_user_id ON series (owner_user_id) WHERE owner_user_id IS NOT NULL;
CREATE INDEX idx_series_owner_organization_id ON series (owner_organization_id) WHERE owner_organization_id IS NOT NULL;
CREATE INDEX idx_series_creator_user_id ON series (creator_user_id);

COMMENT ON TABLE series IS '시리즈(글의 순서 있는 묶음)';
COMMENT ON COLUMN series.owner_user_id IS '시리즈를 가진 사용자(조직 시리즈면 NULL)';
COMMENT ON COLUMN series.owner_organization_id IS '시리즈를 가진 조직(개인 시리즈면 NULL)';
COMMENT ON COLUMN series.creator_user_id IS '시리즈를 만든 사용자';
COMMENT ON COLUMN series.description IS '시리즈 소개(없으면 NULL)';
