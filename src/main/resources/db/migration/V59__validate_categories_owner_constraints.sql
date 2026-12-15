-- V58에서 NOT VALID로 추가한 소유자 제약을 V58과 다른 트랜잭션에서 검증한다.
-- VALIDATE CONSTRAINT는 SHARE UPDATE EXCLUSIVE 락만 잡아 기존 행을 훑는 동안 읽기·쓰기를 막지 않는다.
-- 기존 행은 모두 user_id가 있고 organization_id가 NULL이라 두 검증은 통과한다.
ALTER TABLE categories VALIDATE CONSTRAINT fk_categories_organization_id;
ALTER TABLE categories VALIDATE CONSTRAINT ck_categories_single_owner;
