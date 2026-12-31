CREATE INDEX CONCURRENTLY idx_links_preview_status_pending
    ON links (created_at_utc)
    WHERE preview_status = 'PENDING';
