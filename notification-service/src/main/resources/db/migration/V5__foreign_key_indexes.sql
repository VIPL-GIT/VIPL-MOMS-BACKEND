-- Phase 6 performance: PostgreSQL does not index foreign-key columns automatically. Without these, joins and
-- every delete or key update on the parent table scan the child table (found with pg_constraint / pg_index).
CREATE INDEX IF NOT EXISTS idx_notification_deliveries_template_id ON notification_deliveries (template_id);
