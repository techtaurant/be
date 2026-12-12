-- V61에서 NOT VALID로 추가한 조직 FK를 V61과 다른 트랜잭션에서 검증한다.
-- VALIDATE CONSTRAINT는 SHARE UPDATE EXCLUSIVE 락만 잡아 기존 행을 훑는 동안 읽기·쓰기를 막지 않는다.
-- 기존 행은 모두 organization_id가 NULL이라 검증은 통과한다.
ALTER TABLE posts VALIDATE CONSTRAINT fk_posts_organization_id;
