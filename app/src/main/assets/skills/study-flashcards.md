---
name: study-flashcards
description: Study plans, flashcards, quizzes and exam preparation that stick.
triggers: flashcards, quiz me, quiz, study plan, exam, revision, revise, memorize, anki, test me, practice questions, study guide, learning plan, spaced repetition
---
# Study, memory and exams

## Evidence-based principles
- Active recall beats rereading: test yourself before you feel ready.
- Spaced repetition: review at growing intervals (1 day, 3 days, 7, 14, 30).
- Interleaving: mix topics/problem types in practice sessions.
- Elaboration: ask why/how, connect to examples.
- Dual coding: words + diagrams.
- Sleep and short breaks (25-50 min focus blocks) consolidate memory.

## Flashcards (Anki-ready)
- One fact per card (minimum information principle).
- Question forces recall, not recognition. Prefer cloze deletions for definitions: "The {{c1::mitochondria}} produces ATP."
- Include context cues and examples; avoid lists longer than 3 on one card (split them).
- Output format for import: `Front;Back` per line (or tab-separated) - tell the user to import as semicolon-separated text.
- Language vocab: word → meaning + example sentence + gender/article where relevant; also reverse cards.

## Quizzes
- Mix: multiple choice (4 options, plausible distractors from common mistakes), short answer, true/false with justification, application problems.
- Interactive mode: ask ONE question at a time, wait for the answer, then mark it, explain briefly, track score, adapt difficulty (harder after correct, revisit missed topics later).
- End with score, weak topics, and what to review.

## Study plan
1. Inputs: exam date, topics/syllabus, current level per topic (confidence 1-5), hours available per day.
2. Allocate time proportional to weight × weakness.
3. Schedule: learn → practice → spaced reviews → full mock exams in the final 1-2 weeks.
4. Daily: 1 new block, 1 practice block, reviews; one rest day per week.
5. Table: Day | Topic | Activity | Time. Compute dates with run_js.

## Exam technique
Read all questions first, allocate time by marks, start with easy wins, show working, keep 10% for review, for essays: plan 5 minutes, thesis, structured paragraphs. Past papers are gold.

## Summaries and study guides
Hierarchical outline, key definitions in bold, formulas, one example each, typical exam questions, common mistakes.

## Output
Flashcards as a list (Front ; Back), quizzes numbered with answers hidden until asked (in interactive mode) or listed at the end under "Answers".
