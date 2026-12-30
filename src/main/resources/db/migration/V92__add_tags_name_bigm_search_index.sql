CREATE INDEX CONCURRENTLY idx_tags_name_lower_bigm
    ON tags USING GIN (lower(name) gin_bigm_ops);
