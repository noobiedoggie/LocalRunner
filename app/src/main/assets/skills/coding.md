---
name: coding
description: Write correct, clean code in any language, from scripts to apps.
triggers: write code, code for, program, function that, script, implement, algorithm, coding, programming, class that, refactor, snippet, leetcode
---
# Writing code

## Before coding
- Restate the task in one line; identify inputs, outputs, constraints, environment (language/version, framework, OS, libraries allowed).
- If the request is ambiguous in a way that changes the design, ask one question; otherwise choose sensible defaults and state them.
- Prefer the standard library and the project's existing patterns over new dependencies.

## Write
1. Simplest correct solution first. Readability over cleverness.
2. Clear names (verbs for functions, nouns for data), small functions with one job.
3. Handle edge cases: empty input, null/None, zero, negative, huge sizes, unicode, duplicates, off-by-one, time zones, concurrency.
4. Validate input at trust boundaries (user input, network, files). Never build SQL/shell commands with string concatenation; use parameters.
5. Errors: fail loudly with useful messages; don't swallow exceptions; clean up resources (with/try-finally/defer/use).
6. Complexity: state big-O when it matters; avoid accidental O(n²) on large data (use sets/maps).
7. Comments explain why, not what. Docstring for public functions.
8. Include a minimal usage example or test (assert-based) for non-trivial logic.

## Language defaults
- Python 3.11+: type hints, f-strings, pathlib, dataclasses, `if __name__ == "__main__":`.
- JavaScript/TypeScript: const/let, async/await, strict TS types, no `any` without reason.
- Java/Kotlin: null-safety, immutability, standard collections, coroutines for Kotlin async.
- C/C++: RAII, bounds checks, `std::vector`/`std::string`, no raw new/delete in C++.
- Go: error returns checked, small interfaces, context for cancellation.
- Rust: ownership-friendly APIs, `Result` with `?`, no `unwrap` in library code.
- Shell: `set -euo pipefail`, quote variables.

## Verify
- Trace the code with one normal and one edge input mentally.
- For pure computations in JavaScript you can actually run them with run_js to check output before answering.
- Double-check API names and signatures you are not sure of; say so if unsure rather than inventing functions.

## Output format
1. One-sentence approach (skip for trivial asks).
2. The complete code in one fenced block with the language tag; full files when the user needs to paste them, diffs/snippets only when they are editing existing code.
3. How to run it (command), dependencies to install.
4. Short notes: assumptions, limitations, next improvements (max 3 bullets).
Don't pad with explanations of every line unless the user is learning.
