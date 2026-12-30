CREATE INDEX CONCURRENTLY idx_links_canonical_url_lower_bigm
    ON links USING GIN (lower(substring(canonical_url from 9)) gin_bigm_ops);
