-- Staff app approvals: leave requests awaiting a decision, oldest first.
CREATE INDEX IF NOT EXISTS idx_staff_leave_pending ON staff_leave_records (from_date, id) WHERE status = 'REQUESTED';
