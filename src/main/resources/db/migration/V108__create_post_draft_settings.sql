SET LOCAL lock_timeout = '5s';

CREATE TABLE post_draft_settings (
    post_id UUID PRIMARY KEY REFERENCES posts(id) ON DELETE CASCADE,
    organization_id UUID,
    category_path VARCHAR(500) NOT NULL DEFAULT '',
    tag_names TEXT[] NOT NULL DEFAULT '{}',
    coauthor_ids UUID[] NOT NULL DEFAULT '{}',
    series_id UUID,
    new_series_title VARCHAR(40),
    publish_status post_status NOT NULL DEFAULT 'PUBLISHED',
    CONSTRAINT ck_post_draft_settings_series CHECK (num_nonnulls(series_id, new_series_title) <= 1),
    CONSTRAINT ck_post_draft_settings_publish_status CHECK (publish_status <> 'DRAFT')
);

COMMENT ON TABLE post_draft_settings IS '임시 저장한 글의 발행 설정. 발행하면 지운다';
COMMENT ON COLUMN post_draft_settings.organization_id IS '발행할 조직(내 블로그면 NULL). 나간 조직을 알아채야 하므로 외래 키를 두지 않는다';
COMMENT ON COLUMN post_draft_settings.category_path IS '카테고리 칸에 쓴 글자 그대로';
COMMENT ON COLUMN post_draft_settings.tag_names IS '고른 태그 이름. 아직 없는 태그도 이름만 담고 만들지 않는다';
COMMENT ON COLUMN post_draft_settings.publish_status IS '발행할 때의 공개 범위(PUBLISHED, PRIVATE)';
