SET LOCAL lock_timeout = '5s';

CREATE TYPE review_draft_status AS ENUM ('PENDING', 'PUBLISHED', 'REJECTED');

CREATE TABLE review_drafts (
    id UUID PRIMARY KEY,
    author_user_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    agent_token_id UUID REFERENCES agent_tokens (id) ON DELETE SET NULL,
    organization_id UUID REFERENCES organizations (id) ON DELETE CASCADE,
    referenced_link_id UUID REFERENCES links (id) ON DELETE SET NULL,
    title VARCHAR(200) NOT NULL,
    subtitle VARCHAR(200),
    content TEXT NOT NULL,
    category_path VARCHAR(500),
    status review_draft_status NOT NULL,
    reject_reason VARCHAR(1000),
    resolved_at_utc TIMESTAMPTZ,
    published_post_id UUID REFERENCES posts (id) ON DELETE SET NULL,
    published_agent_token_id UUID REFERENCES agent_tokens (id) ON DELETE SET NULL,
    created_at_utc TIMESTAMPTZ NOT NULL,
    updated_at_utc TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_review_drafts_reject_reason CHECK ((status = 'REJECTED') = (reject_reason IS NOT NULL)),
    CONSTRAINT ck_review_drafts_resolved_at CHECK ((status = 'PENDING') = (resolved_at_utc IS NULL))
);

CREATE INDEX idx_review_drafts_author_user_id_created_at_utc
    ON review_drafts (author_user_id, created_at_utc DESC);
CREATE INDEX idx_review_drafts_published_post_id
    ON review_drafts (published_post_id) WHERE published_post_id IS NOT NULL;

CREATE TABLE review_draft_tags (
    review_draft_id UUID NOT NULL REFERENCES review_drafts (id) ON DELETE CASCADE,
    name VARCHAR(50) NOT NULL,
    position SMALLINT NOT NULL,
    PRIMARY KEY (review_draft_id, name)
);

COMMENT ON TABLE review_drafts IS '에이전트가 올려 사람의 검토를 기다리거나 처리된 글 초안';
COMMENT ON COLUMN review_drafts.author_user_id IS '발행하면 글의 작성자가 될 계정(토큰의 계정)';
COMMENT ON COLUMN review_drafts.agent_token_id IS '초안을 올린 토큰';
COMMENT ON COLUMN review_drafts.reject_reason IS '반려한 사유(반려한 초안에만 있다)';
COMMENT ON COLUMN review_drafts.published_agent_token_id IS '검토 없이 발행한 토큰(사람이 승인했거나 발행하지 않았으면 NULL)';
COMMENT ON COLUMN review_draft_tags.name IS '정리한 태그 이름. 아직 없는 태그일 수 있다';
COMMENT ON COLUMN review_draft_tags.position IS '고른 태그의 순서. 0이 첫 방이다';
