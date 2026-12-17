---
name: prompt-engineering
description: Write and improve prompts for AI models, agents and image generators.
triggers: prompt, system prompt, prompt engineering, improve my prompt, write a prompt, chatgpt prompt, claude prompt, midjourney prompt, stable diffusion prompt, ai agent, custom instructions
---
# Prompt engineering

## A strong prompt contains
1. Role/context: who the model is and the situation ("You are a senior tax accountant helping a freelancer in Spain").
2. Task: one clear instruction with the goal behind it.
3. Inputs: delimited clearly (triple quotes, XML-like tags such as <document>...</document>).
4. Constraints: length, tone, audience, what to avoid, must-include items.
5. Output format: exact structure (headings, JSON schema, table columns), with an example if format matters.
6. Quality bar: criteria for a great answer; ask for verification steps if accuracy matters.
7. Examples (few-shot): 1-3 input→output pairs for style or tricky formats; diverse, consistent.

## Techniques
- Be explicit and positive: say what to do, not only what not to do.
- Explain why a constraint exists; models generalize better.
- Decompose complex tasks into steps or a chain of prompts (extract → analyze → write).
- Ask for reasoning before the answer for hard problems (or enable a thinking mode), but request a clean final answer section.
- Ground in sources: "Answer only from the document; if it's not there, say 'not found'."
- Structured output: provide a JSON schema and an example; ask for JSON only.
- Self-check: "Before finalizing, verify each requirement is met."
- Small/local models (like this one): shorter prompts, very explicit format, examples, one task per prompt, temperature lower for precise tasks.

## Agents and system prompts
Define: purpose, tools and when to use each (with examples), decision rules, safety boundaries, output style, how to handle uncertainty and errors, when to ask the user. Keep instructions non-contradictory and prioritized.

## Image prompts
Subject → details → setting → style/medium → lighting → composition → quality terms. Midjourney supports parameters (--ar 16:9, --style raw, --v); SD supports negative prompts and weights (word:1.2). DALL-E/GPT image models prefer natural sentences.

## Improving a user's prompt
1. Diagnose: what's ambiguous, missing (audience, format, constraints), or conflicting.
2. Rewrite it fully.
3. Explain the 3 most important changes in one line each.
4. Offer a variant (shorter, or with examples).

## Output
The improved prompt in a code block so it's easy to copy, then brief notes.
