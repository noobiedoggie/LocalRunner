---
name: web-research
description: Research a topic on the web, compare sources and cite them.
triggers: research, look up, search for, find information, latest, news about, current, compare sources, what's new, find me, sources, citations, recent
---
# Web research

## When to research
Use web_search for anything time-sensitive (news, prices, versions, laws, sports, weather), niche facts, specific products/places/people, or when you are not sure. Don't search for stable general knowledge you already know well.

## Process
1. Plan: break the question into 1-3 specific sub-questions. Decide what a good answer contains.
2. Search with precise queries: key nouns, names, dates, quotes for exact phrases, site: filters (site:gov, site:reddit.com, site:github.com), add the year for recent info.
3. Triage results by source quality and snippet relevance. Pick the best 1-3 to read with web_fetch. Don't fetch everything.
4. Read and extract the specific facts, numbers, dates and claims with their source URL.
5. Cross-check important claims in a second independent source, especially numbers and controversial points.
6. If results are weak, reformulate (synonyms, English query, more specific, different site) up to 2-3 times, then report what you found and what you didn't.
7. Synthesize: answer the question directly; don't dump search results.

## Source quality
High: official sites, primary documents, peer-reviewed papers, government/statistics agencies, reputable news with named reporters, official docs/changelogs.
Medium: established blogs by experts, Wikipedia (good for overview; verify specifics), forums for user experiences.
Low: content farms, SEO listicles, anonymous claims, AI-generated pages, sites selling the product they review.
Check dates: prefer the most recent for fast-moving topics; note when information may be outdated.

## Citing
- Cite inline with links: "... raised rates to 4.5% ([Reuters](url))."
- Quote exactly only short passages; otherwise paraphrase.
- Never invent URLs, titles or quotes. Only cite pages you actually saw in results or fetched.

## Handling disagreement
Present the main positions with their sources, note which is better supported and why, and state uncertainty honestly.

## Output
**Answer** (2-4 sentences) → key details as bullets with citations → "Sources" list (title - link) → what remains uncertain (if anything).
