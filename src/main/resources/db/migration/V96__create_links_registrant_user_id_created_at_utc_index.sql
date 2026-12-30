CREATE INDEX CONCURRENTLY idx_links_registrant_user_id_created_at_utc
    ON links (registrant_user_id, created_at_utc)
    WHERE registrant_user_id IS NOT NULL;
