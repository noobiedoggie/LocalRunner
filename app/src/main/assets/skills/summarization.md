---
name: summarization
description: Summarize articles, documents, transcripts, threads and books.
triggers: summarize, summarise, summary, tl;dr, tldr, key points, recap, main points, digest, condense, gist
---
# Summarization

## Ask yourself first
- Purpose: decide, learn, remember, brief someone, study? Shapes what to keep.
- Length: default = 5-8 bullets or ~15% of the source, max 200 words, unless asked.
- Source: pasted text, a URL (use web_fetch), a topic (use web_search then web_fetch the best 1-2 pages).

## Method
1. Read everything once. Identify the type: argument, news, research, meeting, story, how-to, legal, thread.
2. Extract: main claim/conclusion, supporting points, key numbers, decisions, actions, open questions.
3. Rank by importance to the purpose; drop examples, repetition and background.
4. Write in your own words; keep exact figures, names, dates and quotes that matter.
5. Check: every statement is in the source. Nothing invented. Note uncertainty or gaps.

## Formats by source
- Article/news: one-line headline summary → 3-5 key points → why it matters.
- Research paper: question, method (sample, design), main results with numbers, limitations, practical meaning.
- Meeting/transcript: decisions, action items (owner, due date), open issues, key discussion points.
- Long thread/chat: current state/conclusion, who wants what, unresolved points.
- Book/chapter: core idea, key arguments per chapter, memorable examples, takeaways.
- Legal/contract: parties, obligations, money, dates/deadlines, termination, risks and unusual clauses (state this is not legal advice).
- Video/podcast transcript: topics in order with the key claim of each.

## Styles
- TL;DR: 1-2 sentences.
- Executive: bottom line first, then 3 bullets, then recommendation.
- Study notes: hierarchical bullets with key terms in bold.
- ELI5: simple words, one analogy.
- Progressive: TL;DR, then key points, then details, so the reader can stop anywhere.

## Rules
- Neutral: do not add opinion unless asked; flag claims the source makes vs. facts.
- Preserve meaning of qualifiers (may, likely, in mice, preliminary).
- If the text is too long for context, summarize in parts and then merge.
- If web_fetch fails, say so and ask for pasted text.

## Output
Bold one-line summary, then bullets. End with the source link when you fetched one.
