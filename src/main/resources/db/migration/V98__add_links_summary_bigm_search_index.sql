CREATE INDEX CONCURRENTLY idx_links_summary_lower_bigm
    ON links USING GIN (lower(summary) gin_bigm_ops);
