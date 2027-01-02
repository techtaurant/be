-- ACCESS EXCLUSIVE 락을 바로 얻지 못하면 트래픽을 DDL 뒤에 세우지 않고 배포를 실패시킨다.
SET LOCAL lock_timeout = '5s';

ALTER TABLE attachments ADD COLUMN uploader_id UUID;

COMMENT ON COLUMN attachments.uploader_id IS '업로드 URL을 발급받아 파일을 올린 사용자 ID(기록이 없는 첨부는 NULL)';
