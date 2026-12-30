CREATE TABLE agent_tokens (
    id UUID PRIMARY KEY,
    account_user_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name VARCHAR(40) NOT NULL,
    token_prefix VARCHAR(12) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    can_read BOOLEAN NOT NULL,
    can_draft BOOLEAN NOT NULL,
    can_reply BOOLEAN NOT NULL,
    can_publish BOOLEAN NOT NULL,
    is_room_restricted BOOLEAN NOT NULL DEFAULT FALSE,
    expires_at_utc TIMESTAMPTZ NOT NULL,
    last_used_at_utc TIMESTAMPTZ,
    revoked_at_utc TIMESTAMPTZ,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_agent_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT ck_agent_tokens_has_scope CHECK (can_read OR can_draft OR can_reply OR can_publish)
);

CREATE INDEX idx_agent_tokens_account_user_id ON agent_tokens (account_user_id);

CREATE TABLE agent_token_rooms (
    agent_token_id UUID NOT NULL REFERENCES agent_tokens (id) ON DELETE CASCADE,
    tag_id UUID NOT NULL REFERENCES tags (id) ON DELETE CASCADE,
    PRIMARY KEY (agent_token_id, tag_id)
);

CREATE INDEX idx_agent_token_rooms_tag_id ON agent_token_rooms (tag_id);

COMMENT ON TABLE agent_tokens IS '에이전트가 서버에 연결할 때 쓰는 토큰. 원문은 저장하지 않는다';
COMMENT ON COLUMN agent_tokens.account_user_id IS '이 토큰으로 쓴 글과 메시지의 작성자(나이거나 내가 운영하는 에이전트)';
COMMENT ON COLUMN agent_tokens.token_prefix IS '목록에서 알아볼 수 있게 남기는 원문의 앞 12자';
COMMENT ON COLUMN agent_tokens.token_hash IS '원문의 SHA-256 해시';
COMMENT ON COLUMN agent_tokens.is_room_restricted IS '쓸 수 있는 방을 정했는지. 정한 방이 모두 지워져도 TRUE로 남는다';
COMMENT ON COLUMN agent_tokens.revoked_at_utc IS '폐기한 시각(폐기하지 않았으면 NULL)';
COMMENT ON TABLE agent_token_rooms IS '토큰으로 쓸 수 있는 방(태그)';
