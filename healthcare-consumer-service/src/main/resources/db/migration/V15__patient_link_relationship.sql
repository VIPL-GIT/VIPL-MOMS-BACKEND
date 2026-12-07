-- Family members and guardians (4 Dec 2026): an app account may link a record as the patient themself (SELF) or as
-- a family member / guardian (GUARDIAN). Either way the code goes to the contacts on the hospital record, so the
-- record's owner (or the person the hospital recorded for them) authorises it. A record has at most one SELF link.
ALTER TABLE patient_link_challenges ADD COLUMN relationship VARCHAR(20) NOT NULL DEFAULT 'SELF';
ALTER TABLE patient_link_challenges ADD CONSTRAINT ck_patient_link_challenge_relationship CHECK (relationship IN ('SELF', 'GUARDIAN'));
-- Records linked as SELF by more than one account before this version: the earliest link stays SELF, later ones
-- become GUARDIAN (nobody loses access; the record's contacts were sent a code for each link).
UPDATE patient_app_links l SET relationship = 'GUARDIAN', updated_at = now()
WHERE l.status = 'ACTIVE' AND l.relationship = 'SELF'
  AND EXISTS (SELECT 1 FROM patient_app_links e WHERE e.patient_id = l.patient_id AND e.status = 'ACTIVE' AND e.relationship = 'SELF'
              AND (e.linked_at, e.id) < (l.linked_at, l.id));
CREATE UNIQUE INDEX ux_patient_app_link_one_self ON patient_app_links (patient_id) WHERE status = 'ACTIVE' AND relationship = 'SELF';
