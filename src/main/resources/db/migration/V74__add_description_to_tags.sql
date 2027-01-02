-- 락을 바로 얻지 못하면 트래픽을 세우지 않고 배포를 실패시킨다.
SET LOCAL lock_timeout = '5s';

ALTER TABLE tags ADD COLUMN description VARCHAR(100);

COMMENT ON COLUMN tags.description IS '방 소개. 비어 있으면 화면이 기본 문장을 보인다';
