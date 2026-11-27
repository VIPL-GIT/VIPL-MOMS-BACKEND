-- Phase 17: attachments owned by laboratory/imaging orders and invoices, patient release, and safe linking.
-- subject_patient_id: the patient a diagnostic attachment is about (set by the owning service).
-- patient_visible:    set when the owning report is released; the MOMS Patient app shows nothing before that.
-- link_confirmed_at:  set when the owning service's own save committed; an ATTACHED file without it after a grace
--                     period is reported (never deleted) by the reconciliation check.
ALTER TABLE file_objects ADD COLUMN IF NOT EXISTS subject_patient_id UUID;
ALTER TABLE file_objects ADD COLUMN IF NOT EXISTS patient_visible BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE file_objects ADD COLUMN IF NOT EXISTS link_confirmed_at TIMESTAMPTZ;

-- Files linked before this change were linked by completed saves.
UPDATE file_objects SET link_confirmed_at = COALESCE(attached_at, updated_at) WHERE status = 'ATTACHED' AND link_confirmed_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_file_objects_owner_attached
    ON file_objects (tenant_id, category, owner_id) WHERE status = 'ATTACHED';
CREATE INDEX IF NOT EXISTS idx_file_objects_unconfirmed
    ON file_objects (attached_at) WHERE status = 'ATTACHED' AND link_confirmed_at IS NULL;
