-- Phase 6: the reporting-manager foreign key had no index (staff lists and manager lookups scan it).
CREATE INDEX IF NOT EXISTS idx_staff_reporting_manager ON staff (reporting_manager_staff_id) WHERE reporting_manager_staff_id IS NOT NULL;
