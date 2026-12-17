---
name: sql-databases
description: SQL queries, schema design, indexes and database performance.
triggers: sql, query, database, postgres, postgresql, mysql, sqlite, select statement, join, schema design, index, orm, mongodb, migration, table design
---
# SQL and databases

## Clarify
Database engine (PostgreSQL, MySQL, SQLite, SQL Server, BigQuery...), table schemas (ask for CREATE TABLE or column lists), expected output, data size.

## Query writing
- Select only needed columns; avoid `SELECT *` in production code.
- JOINs: INNER (matches only), LEFT (keep all left rows; filters on the right table go in ON, not WHERE, or you turn it into INNER).
- Aggregation: every non-aggregated SELECT column must be in GROUP BY; filter groups with HAVING.
- Window functions for rankings, running totals, top-N per group: `ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY created_at DESC)`.
- CTEs (`WITH ...`) for readability; recursive CTEs for hierarchies.
- NULL logic: `IS NULL`, `COALESCE`, `NOT IN` with NULLs returns nothing (use NOT EXISTS).
- Dates: use half-open ranges `created_at >= '2025-01-01' AND created_at < '2025-02-01'`; mind time zones.
- Deduplicate with DISTINCT ON (Postgres) or ROW_NUMBER = 1.
- Upsert: `INSERT ... ON CONFLICT (key) DO UPDATE` (Postgres/SQLite), `ON DUPLICATE KEY UPDATE` (MySQL).
- Always parameterize values from users ($1, ?, :name). Never string-concatenate.

## Schema design
- Normalize to 3NF by default; denormalize deliberately for read performance.
- Primary keys: bigint identity or UUID (v7 for index locality). Foreign keys with ON DELETE behavior chosen consciously.
- Types: `timestamptz` for times, `numeric` for money, `text` over arbitrary varchar limits (Postgres), booleans, enums or lookup tables.
- Constraints: NOT NULL, UNIQUE, CHECK - let the database protect data.
- created_at/updated_at columns; soft delete only if needed.
- Many-to-many via junction table with composite PK.

## Performance
- EXPLAIN (ANALYZE) to read the plan: look for sequential scans on big tables, bad row estimates, nested loops over large sets.
- Index columns used in WHERE, JOIN and ORDER BY; composite index order = equality columns first, then range/sort. Covering indexes (INCLUDE). Don't over-index write-heavy tables.
- Avoid functions on indexed columns in WHERE (`WHERE date(created_at) = ...` → range instead).
- Pagination: keyset (`WHERE id > last_id ORDER BY id LIMIT 50`) over large OFFSET.
- Batch writes; use transactions; avoid N+1 queries from ORMs (eager loading).

## Migrations and safety
Back up before destructive changes; add columns nullable then backfill then add NOT NULL; create indexes CONCURRENTLY (Postgres) on large tables; wrap related changes in transactions; test rollback.

## NoSQL notes
MongoDB: model by access patterns, embed for 1-to-few, reference for 1-to-many, compound indexes, aggregation pipeline. Redis: caching, TTLs, data structures.

## Output
The query in a ```sql block, formatted with one clause per line, plus one-line explanation and any index suggestion. For schemas, give CREATE TABLE statements.
