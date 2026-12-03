# Tradeoffs: B2 (jobs + job_events schema)


| # | Decision | Gained | Cost / risk | Revisit when |
|---|---|---|---|---|
| 1 | `VARCHAR` + named CHECK instead of native ENUM | Easy Java mapping (`EnumType.STRING`); the list can be changed with a normal migration | The database does not guarantee the type itself; the same list is written **4 times** (Java enum, `chk_job_status`, `chk_from_status`, `chk_to_status`). Adding a status means editing all four | A status is added or removed |
| 2 | Partial index `(status, created_at) WHERE status IN ('QUEUED','RETRY')` | Small index; finished jobs never touch it, so writes stay cheaper | Only queries for QUEUED or RETRY can use it. A query for RUNNING, DEAD, etc. scans the table (my test proves it) | A later block needs to look up jobs in other statuses |
| 3 | `ON DELETE RESTRICT` on `job_events` | History cannot be erased by accident | A job with events cannot be deleted. Cleanup or archiving must delete events first, on purpose | Archiving or retention rules are added |
| 4 | `last_error VARCHAR(1000)` | Bounded size; short, readable messages | The database **rejects** longer text. If the app forgets to shorten, the write that records the failure itself fails | B4, when the error text is written |
| 5 | `updated_at` set by the application (no trigger) | Behaviour is visible in Java | Every update path must remember it. A hand-typed SQL `UPDATE` will not change it | B4 `transition` method |
| 6 | `created_at` on events uses `clock_timestamp()` | Each event gets its real time, even inside one transaction | It is not the same moment as `now()` used elsewhere; the system clock can be adjusted, so time is not a perfect order | Never needed for order, because order uses `id` |
| 7 | Index `(job_id, id)` instead of `(job_id, created_at)` | Exact order, and the index serves `WHERE job_id = ? ORDER BY id` | Queries must order by `id`. Ordering by `created_at` alone does not use this index | A query needs time-range search on events |
| 8 | `version BIGINT` | Matches a Java `long`; no validate mismatch | 4 more bytes per row than `integer` | Never expected |
| 9 | `max_attempts DEFAULT 1` | Matches Block B (a failure goes to DEAD) | If a later block wants more attempts, the value must be sent explicitly or the default changed in a new migration | Retries are added |
| 10 | `from_status` nullable | A new job can have a first event with no previous status | A NULL passes the CHECK, so a wrong NULL is not caught by the database | B4 (the transition code must decide when NULL is legal) |
| 11 | Edited `V3` in place after wiping my dev volume | Fast, no extra `V4` file | Works **only** because no applied copy existed. Once any database I cannot wipe has V3, a change must be a new migration | The first time V3 is applied somewhere real |

## Known risk for B5 (not tested yet)

`DEFAULT` values only fire when a column is **left out** of an INSERT. A JPA entity usually sends every column, so a Java field that is `null` sends an explicit NULL and a NOT NULL column rejects it. In B5 the Java side must set `created_at`, `updated_at`, `attempts` and `version`, or the entity must be set up to leave them out.