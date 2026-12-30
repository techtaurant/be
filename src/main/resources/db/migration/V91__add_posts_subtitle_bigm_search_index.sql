CREATE INDEX CONCURRENTLY idx_posts_subtitle_lower_bigm
    ON posts USING GIN (lower(subtitle) gin_bigm_ops)
    WHERE status = 'PUBLISHED';
