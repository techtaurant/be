CREATE INDEX CONCURRENTLY idx_links_title_lower_bigm
    ON links USING GIN (lower(title) gin_bigm_ops);
