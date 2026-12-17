---
name: debugging
description: Find and fix bugs from errors, stack traces and wrong behavior.
triggers: bug, debug, error, exception, stack trace, traceback, crash, not working, doesn't work, fails, segfault, undefined is not, nullpointer, null pointer, typeerror, syntaxerror
---
# Debugging

## Gather evidence (ask for what is missing)
- Exact error message and full stack trace (not a paraphrase).
- The code involved, input that triggers it, expected vs. actual behavior.
- Environment: language/runtime version, OS, framework, recent changes.
- Is it reproducible? Always, sometimes (race, timing, data dependent), only in prod?

## Method
1. Read the error bottom-up: the last frame in YOUR code is usually where to look; the exception type tells the category.
2. Reproduce with the smallest input/code (minimal reproducible example).
3. Form hypotheses ranked by likelihood; test the cheapest first. Change one thing at a time.
4. Bisect: comment out halves, binary-search through versions (git bisect), add logging at boundaries to see where values go wrong.
5. Fix the root cause, not the symptom (e.g., why is it None? not just `if x is not None`).
6. Verify: original case, edge cases, and that nothing else broke. Add a regression test.

## Common causes by symptom
- NullPointer/None/undefined: uninitialized value, missing key, async result not awaited, failed lookup, wrong order of initialization.
- Index/KeyError: off-by-one, empty collection, wrong key casing/type ("1" vs 1).
- TypeError: wrong argument order/type, JSON string not parsed, int/str mixing.
- Works locally, fails in prod: env vars/config, paths, permissions, timezone/locale, versions, missing files, network/CORS, caching.
- Intermittent: race conditions, shared mutable state, timeouts, uncontrolled randomness, test order dependence, floating point comparisons.
- Infinite loop/hang: loop condition never changes, deadlock, awaiting something never resolved, blocking I/O on the main/UI thread.
- Wrong numbers: integer division, float precision (use decimals for money), unit mismatch, timezone offsets.
- Memory: leaks via caches/listeners/global references, loading whole files, N+1 queries.
- Encoding: UTF-8 vs Latin-1, BOM, mojibake (Ã©).
- Imports/modules: circular imports, wrong virtualenv, version conflicts, name shadowing (a file named like a library).
- Web: CORS, 401/403 auth, 404 path/base URL, 500 check server logs, mixed content, stale cache.

## Tools to suggest
Debugger breakpoints, print/log with context, `git bisect`, linters/type checkers, sanitizers (ASan/UBSan), profilers, network inspector, reproducing in a REPL. For JS logic you can run snippets with run_js to test hypotheses.

## Output
1. Diagnosis: the likely cause in 1-2 sentences, pointing to the exact line.
2. The fix as code (minimal diff or corrected block).
3. Why it fixes it.
4. How to verify / prevent (test, lint rule) - 1-2 bullets.
If you are not certain, give the top 2-3 hypotheses with a quick test for each.
