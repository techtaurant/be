CREATE INDEX CONCURRENTLY idx_messages_root_like_count
    ON messages (like_count DESC, created_at_utc DESC, id DESC)
    WHERE parent_message_id IS NULL AND deleted_at_utc IS NULL;
