-- tells the history of how that job reached its current state


CREATE TABLE job_events (
    id  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    job_id UUID NOT NULL,
    from_status VARCHAR(30),
    to_status VARCHAR(30) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),

    -- CONSTRAINTS

    -- forigen key
    CONSTRAINT fk_job_job_events 
        FOREIGN KEY (job_id)
        REFERENCES jobs(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_from_status CHECK (
        from_status IN (
            'QUEUED',
            'RUNNING',
            'SUCCEEDED',
            'CANCELLED',
            'RETRY',
            'DEAD'
        )
    ),

    CONSTRAINT chk_to_status CHECK (
        to_status IN (
            'QUEUED',
            'RUNNING',
            'SUCCEEDED',
            'CANCELLED',
            'RETRY',
            'DEAD'
        )
    )
);

-- Creating index for this cause 
-- when a query hits for job life cycle it will be usefull
-- job_id helps find events belonging to a particular job.
-- created_at helps retrieve those events chronologically.

-- CREATE INDEX idx_job_events_job_id_created_at 
--     ON job_events(job_id,created_at);
-- we are not using above cause creat_at with now() will create
-- time collsions, so ordering will tie break on id's

CREATE INDEX idx_job_events_job_id_id
        ON job_events (job_id, id);