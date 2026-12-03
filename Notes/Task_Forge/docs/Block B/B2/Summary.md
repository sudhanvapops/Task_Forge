# Summary: B2 (Flyway migration: jobs + job_events)

**Date:** 2026-12-02

## Goal
Put the job data in Postgres: a `jobs` table (current state) and a `job_events` table (history), created by Flyway migrations and protected by constraints and indexes.

## What I built
| File | What it creates |
|---|---|
| `V2__jobs_table.sql` | `jobs` (12 columns, 5 CHECK constraints, partial index `idx_jobs_status_created_at`) |
| `V3__job_events_table.sql` | `job_events` (identity id, FK to `jobs`, 2 CHECK constraints, index on `(job_id, id)`) |
| `MigrationSchemaTest` | 22 tests on a throwaway Postgres container (`com.sudhanva.task_forge.B_Tests.schema`) |

Details are in `design-decisions.md` and `tradeoff.md`.

## Proof it works
- **Flyway:** `flyway_schema_history` shows versions 1, 2, 3, all `success = t`.
- **Schema:** `\d jobs`, `\d job_events` and `\di` show the intended types, defaults, constraints and indexes.
- **Two failures on purpose:**
  - A job with status `INVALID_STATUS` is rejected by `chk_job_status`.
  - An event for a job id that does not exist is rejected by `fk_job_job_events`.
- **Tests:** `Tests run: 22, Failures: 0, Errors: 0, Skipped: 0` (21.38 s).

## Mistakes caught in review and fixed
- The `V3` index statement had no table name after `ON`.
- Event ordering by `created_at` alone is not exact inside one transaction, so ordering now uses `id`.

## Decisions I made
`VARCHAR` + CHECK instead of native ENUM; `max_attempts` default 1; `version BIGINT`; `last_error VARCHAR(1000)` decided by the app; partial index on QUEUED/RETRY; `ON DELETE RESTRICT`; nullable `from_status`; `clock_timestamp()` default; index `(job_id, id)`.

## What I learned
See `TIL.md`.

## Left for later (not part of B2)
- Java entities and the repository (B4/B5).
- The `@Version` behaviour (B6).
- Checking the JPA enum default and the DEFAULT-vs-explicit-NULL risk when I write the entity (B5).
- The B2 coverage check, then B3.