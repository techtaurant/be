SET LOCAL lock_timeout = '5s';

ALTER TABLE post_draft_settings ADD COLUMN attachment_ids UUID[] NOT NULL DEFAULT '{}';

-- 이미 저장한 설정에는 마지막에 보낸 목록이 없으므로, 설정이 없는 임시 저장 글처럼 글에 묶인 이미지를 모두 담는다.
UPDATE post_draft_settings
SET attachment_ids = ARRAY(
    SELECT id
    FROM attachments
    WHERE reference_id = post_draft_settings.post_id
      AND reference_type = 'POST'
);

COMMENT ON COLUMN post_draft_settings.attachment_ids IS '마지막으로 저장할 때 본문에 보인 이미지. 발행할 때 요청에 이미지 목록이 없으면 이 가운데서 확정한다';
