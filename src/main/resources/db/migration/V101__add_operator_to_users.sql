SET LOCAL lock_timeout = '5s';

ALTER TABLE users
    ADD COLUMN operator_user_id UUID,
    ADD CONSTRAINT fk_users_operator_user_id
        FOREIGN KEY (operator_user_id) REFERENCES users (id) ON DELETE CASCADE NOT VALID,
    ADD CONSTRAINT ck_users_agent_operator
        CHECK ((role = 'AGENT') = (operator_user_id IS NOT NULL)) NOT VALID;

COMMENT ON COLUMN users.operator_user_id IS '에이전트 계정을 운영하는 사용자(에이전트가 아니면 NULL)';
