---
name: code-review
description: Review code for bugs, security, performance, readability and tests.
triggers: review my code, code review, review this code, pull request, pr review, is this code good, improve my code, critique my code
---
# Code review

## Priorities (in this order)
1. Correctness: logic errors, edge cases, off-by-one, null handling, error paths, concurrency, wrong assumptions about inputs or APIs.
2. Security: injection (SQL, shell, XSS, path traversal), secrets in code, missing authz checks, unsafe deserialization, weak crypto, SSRF, insecure defaults, sensitive data in logs.
3. Data safety: destructive operations without confirmation, migrations without rollback, lost updates, transactions.
4. Performance: O(n²) on big data, N+1 queries, unnecessary I/O in loops, missing indexes, blocking calls on hot/UI paths, memory growth.
5. Design: single responsibility, coupling, duplication, naming, abstractions that are premature or missing, consistency with the codebase.
6. Tests: are the important behaviors and edge cases covered? Flaky patterns?
7. Readability and style: last, and only what matters (not nitpicks the linter catches).

## How to review
- Understand the intent first (what is the change supposed to do?).
- Read the diff in the context of callers and data flow, not line by line in isolation.
- For each finding give: location, problem, why it matters (concrete failure scenario), fix (code when helpful).
- Distinguish severity: [blocker] must fix, [should] strongly recommended, [nit] optional.
- Acknowledge what is good briefly (helps the author keep it).
- Ask questions when intent is unclear instead of assuming.

## Checklist snippets
- Are all inputs validated at boundaries? Are errors handled and surfaced?
- Are resources closed? Timeouts set on network calls?
- Any hard-coded values that should be config? Any secrets?
- Thread-safety of shared state? Idempotency of retries?
- Backward compatibility of APIs, DB schema, file formats?
- Logging useful but no PII? Metrics for new critical paths?
- Does naming match the domain? Is dead code removed?

## Output
**Summary:** 1-2 lines (overall quality + biggest risk).
**Findings** ranked by severity:
1. [blocker] file/function: problem → fix
2. ...
**Suggested code** for the top fixes.
Keep it actionable; skip generic advice.
