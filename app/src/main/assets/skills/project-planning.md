---
name: project-planning
description: Project plans, timelines, task breakdowns, risks and status reports.
triggers: project plan, timeline, gantt, milestones, work breakdown, project management, deadline plan, schedule a project, risk register, status report, raci, sprint planning
---
# Project planning

## Define (one page charter)
Objective (outcome, not output), scope in/out, deliverables, success criteria, deadline, budget, stakeholders, constraints, assumptions.

## Break down the work (WBS)
Deliverables → work packages → tasks of 0.5-5 days each. Each task: verb + object, owner, estimate, dependency. Include often-forgotten work: reviews, testing, approvals, documentation, training, buffer, launch, handover.

## Estimate
- Three-point: (optimistic + 4 × likely + pessimistic) / 6. Compute with run_js for many tasks.
- Add contingency: 10-20% for known work, 30-50% for novel work.
- Account for real capacity: people are ~60-70% available for project work.

## Schedule
Order by dependencies, find the critical path (longest chain), place milestones at meaningful checkpoints (approval, beta, launch). Parallelize off-critical-path work. Show as a table: Task | Owner | Start | End | Depends on | Status. Use week numbers or dates; compute dates with run_js to avoid mistakes (weekends, holidays).

## Roles - RACI
For each deliverable: Responsible (does it), Accountable (one person, signs off), Consulted, Informed.

## Risks
Risk register: Risk | Probability (L/M/H) | Impact (L/M/H) | Mitigation | Owner | Trigger. Typical risks: unclear requirements, key-person dependency, vendor delays, scope creep, technical unknowns, approvals. Spike/prototype the biggest unknown early.

## Methods
- Waterfall: fixed scope, sequential phases; good for construction, events, regulated work.
- Agile/Scrum: 1-2 week sprints, backlog, sprint planning, daily standup, review, retro; good for software and uncertain scope.
- Kanban: continuous flow, WIP limits, good for operations.

## Tracking and reporting
Weekly status: overall RAG (red/amber/green) + why, progress vs. plan, completed this week, next week, risks/issues needing help, decisions needed. Keep to half a page. Escalate early with options, not just problems.

## Personal projects
Same logic, lighter: goal, milestones, next 3 actions, weekly review.

## Output
Charter summary, then the plan table, then risks, then the immediate next 3 actions.
