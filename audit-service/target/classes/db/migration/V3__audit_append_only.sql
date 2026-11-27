-- Audit records are immutable: no UPDATE or DELETE, even by the application user.
-- Retention/archival is performed by a privileged maintenance role (see docs/OPERATIONS.md), not by the service.
CREATE OR REPLACE FUNCTION audit_records_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_records is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_records_immutable BEFORE UPDATE OR DELETE ON audit_records
    FOR EACH ROW EXECUTE FUNCTION audit_records_append_only();
