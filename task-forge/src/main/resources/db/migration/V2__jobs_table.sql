-- Cretaing table for jobs


-- Type for Job_Status
-- and job_types
-- if we add enum
-- make sure to covert in java
-- default enum when saved as String, from java is mapped as VARCHAR
-- so here making it as TEXT + Constraint check


-- Represents a particular job
-- And its current state
CREATE TABLE jobs (
    -- What the job is
    id UUID PRIMARY KEY,
    type VARCHAR(50) NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    max_attempts INTEGER NOT NULL DEFAULT 1,

    -- Current State
    status VARCHAR(30) NOT NULL DEFAULT 'QUEUED',
    attempts INTEGER NOT NULL DEFAULT 0,
    -- eitther update from java or db trigger
    -- for now app managed
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    last_error VARCHAR(1000),

    -- Concurrency
    version BIGINT NOT NULL DEFAULT 0,


    -- Constraints
    CONSTRAINT chk_attempts CHECK (attempts >= 0),
    CONSTRAINT chk_max_attempts CHECK (max_attempts > 0),
    CONSTRAINT chk_version CHECK (version >= 0),

    CONSTRAINT chk_job_status CHECK (
        status IN (
            'QUEUED',
            'RUNNING',
            'SUCCEEDED',
            'CANCELLED',
            'RETRY',
            'DEAD'
        )
    ),

    CONSTRAINT chk_job_type CHECK (
        type IN (
            'ECHO'
        )
    )

);


-- To Answer Quickly for a Worker
-- give me jobs that are QUEUED
CREATE INDEX idx_jobs_status_created_at 
ON jobs(status,created_at)
-- indexing partialy cause we only need on them
WHERE status IN ('QUEUED','RETRY');