CREATE INDEX CONCURRENTLY idx_users_handle_lower_bigm
    ON users USING GIN (lower(handle) gin_bigm_ops);
