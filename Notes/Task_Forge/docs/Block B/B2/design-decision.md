# Design decisions: B2 (jobs + job_events schema)

---

## 1. Two tables: `jobs` and `job_events`

- **Decision:** `jobs` holds the **current** state of a job (one row per job, updated in place). `job_events` holds the **history** (one new row per status change, never updated).
- **Why:** a worker asks "which jobs are QUEUED?". That is a quick lookup on `jobs`. Rebuilding the current status from a history table would mean finding the latest event of every job.
- **Where each column lives:**
  - What the job is: `id`, `type`, `payload`, `max_attempts`, `created_at`.
  - Current state: `status`, `attempts`, `updated_at`, `started_at`, `finished_at`, `last_error`.
  - Concurrency guard: `version` (the behaviour comes in B6).

## 2. Two migration files, `jobs` first

- **Decision:** `V2` creates `jobs`, `V3` creates `job_events`.
- **Why:** `job_events` has a foreign key to `jobs`, so the parent table must exist first.

## 3. `status` and `type` are `VARCHAR` + a named CHECK, not native Postgres ENUM types

- **Decision:** `status VARCHAR(30)` with `chk_job_status`; `type VARCHAR(50)` with `chk_job_type`.
- **Why:**
  - A Java enum saved as a string (`EnumType.STRING`) arrives at Postgres as text. A native enum column would reject it unless Hibernate is told to use a named enum type.
  - A native enum cannot have values removed.
  - The allowed list lives in Java and in SQL either way.
- **Rule for B5:** map the Java enums with `@Enumerated(EnumType.STRING)`. I believe the JPA default is `ORDINAL` (numbers), which this CHECK would reject.

## 4. Every constraint has a name

- **Decision:** `chk_attempts`, `chk_max_attempts`, `chk_version`, `chk_job_status`, `chk_job_type`, `chk_from_status`, `chk_to_status`, `fk_job_job_events`.
- **Why:** the database error message shows the constraint name, and tests can assert it. A named constraint can also be changed later by name.

## 5. Defaults chosen for `jobs`

| Column | Rule |
|---|---|
| `status` | NOT NULL, default `'QUEUED'` |
| `attempts` | NOT NULL, default 0, CHECK `>= 0` |
| `max_attempts` | NOT NULL, default **1** (Block B: a failed handler goes straight to DEAD), CHECK `> 0` |
| `version` | NOT NULL, default 0, CHECK `>= 0` |
| `created_at`, `updated_at` | NOT NULL, default `now()` |
| `started_at`, `finished_at`, `last_error` | nullable (they are empty until the job reaches that point) |

## 6. `updated_at` is managed by the application

- **Decision:** no database trigger. The code that changes a job must also set `updated_at`.
- **Why:** keeps the logic visible in Java, not hidden in the database.

## 7. `last_error` is `VARCHAR(1000)`, and the app decides what goes in

- **Decision:** short, precise messages, not full stack traces. The app decides the text.
- **Why:** bounded size. The database refuses anything longer than 1000 characters.

## 8. `version` is `BIGINT`

- **Decision:** `version BIGINT NOT NULL DEFAULT 0`.
- **Why:** it matches a Java `long`/`Long`. With `ddl-auto: validate`, a `long` field against an `integer` column would fail at startup.

## 9. Partial index for the worker query

- **Decision:** `CREATE INDEX idx_jobs_status_created_at ON jobs (status, created_at) WHERE status IN ('QUEUED','RETRY')`.
- **Why:** workers ask for the oldest waiting jobs. With `status` first, the rows for one status sit together, already sorted by `created_at`. Limiting the index to the two "waiting" statuses keeps it small, and finished jobs never touch it.
- **Deviation from the block spec:** the spec asked for a plain `(status, created_at)` index. This was a deliberate change.

## 10. `job_events` design

- `id BIGINT GENERATED ALWAYS AS IDENTITY` is the primary key.
- `id` int is enough since its an internal record amnaged no need to beuniqoye globallly.
- `job_id UUID NOT NULL`, with `fk_job_job_events` pointing at `jobs(id)` and **`ON DELETE RESTRICT`**: a job that has history cannot be deleted by accident.
- `from_status` is **nullable** (a brand new job has no previous status). A NULL passes the CHECK on purpose.
- `to_status` is NOT NULL.
- `created_at` defaults to **`clock_timestamp()`**, not `now()`. `now()` is frozen at the start of a transaction, so two events in one transaction would share a time.

## 11. How to read a job's history: `ORDER BY id`

- **Decision:** the index is `(job_id, id)`. It **replaced** the first version, `(job_id, created_at)`.
- **Why:** `id` always increases, so it gives the exact order. `created_at` can tie or, if the system clock is adjusted, go backwards.

## 12. Tests assert the named constraints

- **Decision:** `MigrationSchemaTest` runs the real migrations on a throwaway Postgres container. Each rule is tested by trying to break it, and the test checks that the failure comes from the expected constraint name.
- **Result:** 22 tests, 0 failures.