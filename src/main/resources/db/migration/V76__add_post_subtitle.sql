-- ACCESS EXCLUSIVE 락을 바로 얻지 못하면 트래픽을 DDL 뒤에 세우지 않고 배포를 실패시킨다.
SET LOCAL lock_timeout = '5s';

ALTER TABLE posts ADD COLUMN subtitle VARCHAR(200);

COMMENT ON COLUMN posts.subtitle IS '글 목록과 메시지 카드에서 제목 아래에 보이는 부제(없으면 NULL)';
