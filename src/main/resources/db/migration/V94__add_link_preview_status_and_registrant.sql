SET LOCAL lock_timeout = '5s';

CREATE TYPE link_preview_status AS ENUM ('PENDING', 'COMPLETED', 'FAILED');
ALTER TABLE links ADD COLUMN preview_status link_preview_status NOT NULL DEFAULT 'COMPLETED';
ALTER TABLE links ADD COLUMN registrant_user_id UUID;
ALTER TABLE links
    ADD CONSTRAINT fk_links_registrant_user_id
        FOREIGN KEY (registrant_user_id) REFERENCES users(id) ON DELETE SET NULL NOT VALID;

COMMENT ON COLUMN links.registrant_user_id IS '링크를 처음 등록한 사용자(수집한 링크이거나 사용자가 삭제되면 NULL)';
