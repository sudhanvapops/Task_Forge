# TIL: things I learned in B2

## Flyway
- A migration is a file named `V<number>__description.sql` (two underscores). Versions run in numeric order, each once.
- Flyway keeps a logbook table, `flyway_schema_history`. Each row stores the version, the script name, a **checksum**, who installed it, when, how long it took, and `success`.
- On startup Flyway recomputes the checksum of every applied file. If I edit an applied file, validation fails and the app does not start. The fix is a **new** forward migration.
- Spring Boot runs Flyway before my code, and `ddl-auto: validate` only checks that entities match the tables.

## psql
- `\dt` lists tables, `\d table` shows columns and constraints, `\di` lists indexes, `\q` quits.
- Backslash commands are for psql only. They are not SQL and do not go inside a migration file.
- Run it in my setup with `docker exec -it task-forge-dev psql -U sudhanva -d task-forge`.

## Column types
- `uuid`, `text`, `varchar(n)`, `integer` (about 2.1 billion max), `bigint`, `jsonb`.
- `varchar(n)` rejects longer text. `jsonb` rejects invalid JSON.
- With `ddl-auto: validate`, a Java `long` against an `integer` column fails, so the types must agree.

## NOT NULL, DEFAULT, identity
- A DEFAULT only fires when the column is **left out** of the INSERT. An explicit NULL is still NULL, and a NOT NULL column rejects it.
- An identity column hands out ids from a sequence. Gaps are normal after a rollback.

## Time
- `timestamptz` stores one exact moment. Plain `timestamp` has no time zone.
- `now()` returns the time the **transaction started**, so it stays the same for the whole transaction. `clock_timestamp()` returns the real clock time every call.

## Constraints
- A named CHECK gives a readable error. A NULL **passes** a CHECK, so I need NOT NULL as well when NULL is not allowed.
- A foreign key blocks inserts for a missing parent. `ON DELETE RESTRICT` blocks deleting a parent that still has children.
- Postgres does **not** create an index on a foreign key column. It only does that for the primary key.

## Indexes
- A composite index `(a, b)` is sorted by `a`, then by `b` inside each `a`. It helps queries that filter on `a`, not queries that filter only on `b`.
- With `WHERE a = ? ORDER BY b`, no separate sort is needed.
- A **partial index** only covers rows matching its `WHERE`. A query can use it only if its own `WHERE` falls inside that condition.
- On a tiny table Postgres picks a Seq Scan even when an index exists. `SET LOCAL enable_seqscan = off` inside a transaction lets me see whether the index **could** be used.
- Every index slows writes, so add one for a query I actually run.

## Enums
- A native Postgres ENUM can gain values but never lose them.
- A Java enum saved as a string arrives as text, which a native enum column rejects. That is why I used `VARCHAR` + CHECK.
- I believe the JPA `@Enumerated` default is `ORDINAL` (numbers), so I must use `EnumType.STRING`.

## Testing
- Testcontainers resolves at **2.0.5** in my project (checked with `mvn dependency:tree | findstr testcontainers`).
- In Testcontainers 2.x the Postgres class is `org.testcontainers.postgresql.PostgreSQLContainer`, not the 1.x `org.testcontainers.containers` one **(verify if it ever fails to compile)**.
- A good schema test tries to break each rule and asserts the **constraint name** in the error, not just "some error".
- `SET` on a pooled connection stays after it is returned to the pool. Use `SET LOCAL` inside a transaction and roll back.
