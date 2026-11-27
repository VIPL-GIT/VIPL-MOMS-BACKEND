-- Phase 6 relationship integrity. NOT VALID: enforced for every new or changed row from now on, without failing
-- the migration on a database that already holds orphans. Find any with docs/RELATIONSHIP_INTEGRITY.md, repair,
-- then run ALTER TABLE ... VALIDATE CONSTRAINT ... (takes only a SHARE UPDATE EXCLUSIVE lock).

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_clinical_document_supersedes') THEN
        ALTER TABLE clinical_documents ADD CONSTRAINT fk_clinical_document_supersedes FOREIGN KEY (supersedes_id) REFERENCES clinical_documents(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_clinical_documents_supersedes_id ON clinical_documents (supersedes_id) WHERE supersedes_id IS NOT NULL;

