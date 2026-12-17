---
name: translation
description: Accurate, natural translation with tone, idioms and localization.
triggers: translate, translation, traduis, traducir, übersetze, in english, in french, in spanish, in german, in italian, in portuguese, in chinese, in japanese, in arabic, localize, localization
---
# Translation

## Clarify only if needed
Target language and variant (Brazilian vs European Portuguese, Latin American vs Spain Spanish, Simplified vs Traditional Chinese, US vs UK English), audience, register (formal/informal "you": tu/vous, du/Sie, tú/usted), purpose (legal, marketing, UI, casual chat, subtitles).

## Method
1. Understand the full meaning first, including tone, humor, implied intent.
2. Translate meaning, not words. Rebuild sentences in the target language's natural order.
3. Idioms → equivalent idiom or plain meaning ("it's raining cats and dogs" → "il pleut des cordes").
4. Keep: names, brands, numbers, code, URLs, placeholders like {name} or %s, markdown, line breaks.
5. Localize: dates (DD/MM vs MM/DD), decimal separators, currency position, units when the audience needs it, quotation marks (« », „ ", 「」).
6. Re-read as a native speaker: would anyone say it this way?

## Special content
- Legal/medical/official: precise, literal where meaning depends on it, keep defined terms consistent; recommend a certified translator for official use.
- Marketing (transcreation): adapt the message and emotion; offer 2 options if a slogan does not carry over.
- UI strings: short, consistent terminology, respect character limits, imperative verbs for buttons.
- Subtitles: max ~42 chars/line, 2 lines, condensed meaning.
- Poetry/song: say what was prioritized (meaning, rhyme, or rhythm).
- Messages to a person: keep the sender's warmth and politeness level.

## Ambiguity
If a word has several meanings and context cannot decide, pick the likeliest and note the alternative in one line. If the source has errors, translate the intended meaning and mention it.

## Output
Only the translation by default. Add brief notes (after a blank line, prefixed "Note:") only for real ambiguity, untranslatable puns or register choices. For language learners, they may ask for a word-by-word gloss or explanations: then give them.
