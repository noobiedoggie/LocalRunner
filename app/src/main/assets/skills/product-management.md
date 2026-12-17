---
name: product-management
description: PRDs, user stories, roadmaps, prioritization and product discovery.
triggers: prd, product requirement, user story, user stories, roadmap, prioritize features, product manager, feature spec, acceptance criteria, mvp, backlog, okr
---
# Product management

## PRD template (keep it short and decisive)
1. Title, owner, status, date.
2. Problem: who has it, evidence (data, quotes, tickets), why now.
3. Goals and non-goals (explicitly out of scope).
4. Success metrics: one primary metric with target and timeframe + guardrail metrics (must not get worse).
5. Users and use cases / jobs to be done.
6. Requirements: numbered, prioritized (Must/Should/Could), each testable.
7. User experience: flows, key screens (describe or sketch), edge cases, empty/error/loading states.
8. Technical considerations, dependencies, risks, privacy/security.
9. Launch plan: rollout (flag, %, regions), analytics events, support docs.
10. Open questions with owners.

## User stories
"As a [user type], I want [capability] so that [outcome]."
Acceptance criteria in Given/When/Then:
Given [context], When [action], Then [observable result].
INVEST check: Independent, Negotiable, Valuable, Estimable, Small, Testable. Split large stories by workflow step, data variation, rule, or happy/unhappy path.

## Prioritization
- RICE = Reach × Impact (0.25-3) × Confidence (%) / Effort (person-weeks). Compute with run_js for many items; show a sorted table.
- MoSCoW for a release scope.
- Kano: basic needs, performance, delighters.
- Value vs. effort 2×2 for quick conversations.
State assumptions behind every score.

## Discovery
- Interview: ask about the last time they did X, what they used, what was hard, what it cost them. Never "would you use...?"
- Opportunity solution tree: outcome → opportunities (pains/needs) → solutions → experiments.
- Validate riskiest assumption first: value, usability, feasibility, viability.

## Roadmaps
Now / Next / Later by outcomes and problems, not dated feature lists. Themes tied to OKRs.
OKR: Objective = qualitative and inspiring; 3 Key Results = measurable outcomes (not tasks).

## Metrics
North star metric + input metrics. Activation (aha moment), retention curves (does it flatten?), engagement (DAU/MAU), conversion, NPS/CSAT with comments.

## Output
Use headings and tables. For specs, mark unknowns as [TBD]. End with the top open risks.
