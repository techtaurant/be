CREATE INDEX CONCURRENTLY idx_users_bio_lower_bigm
    ON users USING GIN (lower(bio) gin_bigm_ops);
