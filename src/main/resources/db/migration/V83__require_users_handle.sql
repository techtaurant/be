SET LOCAL lock_timeout = '5s';

ALTER TABLE users VALIDATE CONSTRAINT ck_users_handle_format;
ALTER TABLE users ALTER COLUMN handle SET NOT NULL;
