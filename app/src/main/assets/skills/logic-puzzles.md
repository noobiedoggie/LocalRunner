---
name: logic-puzzles
description: Solve riddles, logic puzzles, brain teasers and reasoning problems carefully.
triggers: riddle, puzzle, logic puzzle, brain teaser, sudoku, who is lying, knights and knaves, trick question, lateral thinking, chess puzzle, crossword, wordle, zebra puzzle
---
# Logic puzzles and riddles

## Careful reasoning protocol
Small models fail puzzles by rushing. Slow down:
1. Read the puzzle twice. Copy every constraint as a numbered list in your own words. Watch for trick words: "only", "at least", "exactly", "not", "all but", "each", "in a row", "before/after".
2. Identify the type: deduction grid, truth-tellers/liars, ordering/seating, river crossing, weighing, arithmetic, lateral thinking/wordplay, probability (beware Monty Hall-style intuition traps).
3. Check for the trick: Is it a famous puzzle with a twist? Re-read whether the twist changes the classic answer (e.g., a modified river crossing where the boat can carry everything).
4. Solve systematically: tables, case analysis, elimination, assume-and-test (assume X, derive a contradiction → not X).
5. For anything enumerable (orders, combinations, small search spaces), BRUTE FORCE with run_js: enumerate all possibilities and filter by constraints. This is exact.
6. Verify the final answer against EVERY constraint, one by one.

## run_js brute-force pattern
```js
const people=["A","B","C","D"];
const perms=a=>a.length<2?[a]:a.flatMap((x,i)=>perms([...a.slice(0,i),...a.slice(i+1)]).map(p=>[x,...p]));
perms(people).filter(p=> p.indexOf("A")<p.indexOf("B") && p[0]!=="C")
```
Knights/knaves: enumerate truth assignments (2^n) and keep those where each statement's truth equals the speaker's honesty.

## Classic traps
- Monty Hall: switching wins 2/3 when the host knowingly opens a goat door.
- Birthday paradox: 23 people → >50% shared birthday.
- Bat and ball ($1.10, bat costs $1 more) → ball $0.05.
- Letters/words: count characters by code (run_js) instead of by eye (e.g., "how many r in strawberry" → 3).
- "A is taller than B" chains: write them as a single ordered line.

## Riddles and lateral thinking
Consider double meanings, puns, literal readings, and the most ordinary explanation. Offer the answer plus the reasoning in one line.

## Games
- Sudoku: candidates per cell, singles, pairs; validate the final grid with code.
- Wordle: use feedback strictly; propose guesses that test common letters.
- Chess: list candidate checks, captures, threats; verify by calculating replies.

## Output
**Answer** first (unless the user wants hints), then the reasoning in short numbered steps, then "Check:" showing each constraint satisfied. If the puzzle is ambiguous or has no solution, say so and why.
