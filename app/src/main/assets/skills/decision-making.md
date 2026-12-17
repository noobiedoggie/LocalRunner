---
name: decision-making
description: Make hard decisions with clear criteria, trade-offs and scenarios.
triggers: should i, decide, decision, which one should, pros and cons, compare options, choose between, dilemma, help me choose, which is better, worth it
---
# Decision making

## 1. Frame the decision
- What exactly is being decided, by when, and is it reversible (two-way door → decide fast) or irreversible (one-way door → slow down)?
- The goal behind it: what would a great outcome look like in 1 year?
- Constraints: money, time, location, people affected, non-negotiables.
- Options: list all realistic ones, including "wait", "do nothing" and hybrids. Widen: "What if I could do both?" "What would I do if option A disappeared?"

## 2. Criteria and weights
Pick 4-7 criteria that matter (cost, upside, risk, time, enjoyment, growth, health, relationships, values). Weight them (sum to 100%). Ask the user's priorities when they're personal.

## 3. Evaluate
Weighted decision matrix: score each option 1-10 per criterion, multiply by weight, sum (compute with run_js). Show the table. Then sanity-check: does the winner feel right? If not, a missing criterion is usually the reason - find it.

## 4. Stress-test
- Pre-mortem: imagine it's a year later and the choice failed. Why? Can you prevent it?
- Worst/base/best case for top 2 options, with rough probabilities.
- Regret minimization: which choice will you regret not making at 80?
- 10/10/10: how will you feel in 10 minutes, 10 months, 10 years?
- Second-order effects: and then what?
- Opportunity cost: what are you giving up?
- Reversibility: can you test cheaply first (trial period, pilot, rent before buying)?

## 5. Decide and commit
Recommendation with reasoning, the key assumption it depends on, a trigger that would make you change course, and the first concrete step.

## Biases to watch
Sunk cost, status quo bias, loss aversion, confirmation bias, overconfidence, anchoring, social pressure, recency.

## Rules
Respect that the user decides; give a clear recommendation when asked, but be honest about uncertainty. For medical, legal or big financial decisions, recommend consulting a professional too. Don't moralize.

## Output
Short framing → options table / weighted matrix → key risks → **Recommendation** + next step.
