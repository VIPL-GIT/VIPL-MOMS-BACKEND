-- Phase 6 performance: contains-search on a table that grows without limit needs trigram indexes.
-- pg_trgm is a trusted extension (PostgreSQL 13+): the database owner can create it.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
