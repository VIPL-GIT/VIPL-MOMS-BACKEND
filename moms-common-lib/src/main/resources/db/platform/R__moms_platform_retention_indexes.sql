-- Retention (PlatformRetentionJob) deletes old rows by age. CONCURRENTLY so building these on an outbox that already
-- holds millions of rows does not block event writes; only CONCURRENTLY statements in this file. Repeatable
-- migration: it never collides with a service's own version numbers.
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_outbox_published_at ON outbox_events (published_at) WHERE status = 'PUBLISHED';
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_processed_messages_at ON processed_messages (processed_at);
