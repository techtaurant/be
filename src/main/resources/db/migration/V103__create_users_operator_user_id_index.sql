CREATE INDEX CONCURRENTLY idx_users_operator_user_id
    ON users (operator_user_id)
    WHERE operator_user_id IS NOT NULL;
