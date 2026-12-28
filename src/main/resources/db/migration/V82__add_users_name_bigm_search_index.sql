CREATE INDEX CONCURRENTLY idx_users_name_lower_bigm
    ON users USING GIN (lower(name) gin_bigm_ops);
