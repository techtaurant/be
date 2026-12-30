CREATE INDEX CONCURRENTLY idx_tags_description_lower_bigm
    ON tags USING GIN (lower(description) gin_bigm_ops);
