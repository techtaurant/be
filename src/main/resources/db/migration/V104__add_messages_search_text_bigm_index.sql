CREATE INDEX CONCURRENTLY idx_messages_search_text_lower_bigm
    ON messages USING GIN (lower(search_text) gin_bigm_ops)
    WHERE deleted_at_utc IS NULL;
