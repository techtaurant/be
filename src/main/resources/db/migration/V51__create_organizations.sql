-- 생성자를 삭제해도 여러 사람이 함께 쓰는 조직은 사라지면 안 되므로 created_by에는 cascade를 두지 않는다.
CREATE TABLE organizations (
    id UUID PRIMARY KEY,
    name VARCHAR(30) NOT NULL,
    description VARCHAR(100),
    logo_attachment_id UUID,
    created_by UUID NOT NULL REFERENCES users(id),
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL
);

-- 조직 이름은 대소문자를 구분하지 않고 서비스 전체에서 겹칠 수 없다.
CREATE UNIQUE INDEX uk_organizations_name_lower ON organizations (lower(name));

COMMENT ON TABLE organizations IS '조직';
COMMENT ON COLUMN organizations.logo_attachment_id IS '로고 첨부파일 식별자';
COMMENT ON COLUMN organizations.created_by IS '조직을 만든 사용자 식별자';
