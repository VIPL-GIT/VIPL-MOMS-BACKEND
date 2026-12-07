-- One row per scheduled job: lets a job run on one instance at a time (see ClusterJobLock). Scale update, 6 Dec 2026.
CREATE TABLE IF NOT EXISTS moms_job_locks (
    name VARCHAR(120) PRIMARY KEY,
    locked_until TIMESTAMPTZ NOT NULL,
    locked_at TIMESTAMPTZ NOT NULL,
    locked_by VARCHAR(160) NOT NULL
);
