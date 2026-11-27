-- Phase 6 performance: contains-search ("ravi", "98490", "MRN0012") on lakhs of patients needs trigram indexes.
-- pg_trgm is a trusted extension (PostgreSQL 13+): the database owner can create it without superuser.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
