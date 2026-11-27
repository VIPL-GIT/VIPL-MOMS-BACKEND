-- Phase 6 performance: contains-search on lakhs of appointments needs trigram indexes (pg_trgm is a trusted
-- extension: the database owner can create it).
CREATE EXTENSION IF NOT EXISTS pg_trgm;
