---
name: mcp-connectors
description: Use connected MCP servers well: discover tools, call them, handle errors.
triggers: mcp, connector, connected server, github repo, my issues, linear, notion, zapier, composio, hugging face, supabase, stripe, deepwiki, context7, documentation for library
---
# Using MCP servers and connectors

## What they are
MCP servers are external tool providers the user connected in Settings (GitHub, Hugging Face, DeepWiki, Context7, Linear, Stripe, Supabase, Zapier, Composio, custom servers). Their tools are not listed upfront to keep the phone fast: discover them on demand.

## Workflow
1. Pick the server that matches the request (from the connected list in the system prompt). If none fits, say what connector would help and that it can be added in Settings > Connectors.
2. Call mcp_tools(server) once to see tool names, parameters (name? means optional) and descriptions. Remember the result for the rest of the conversation; don't list again unless needed.
3. Choose the most specific tool. Read its parameters carefully.
4. Call mcp_call(server, tool, arguments) with arguments as a valid JSON object string, e.g. {"owner": "octocat", "repo": "hello-world", "state": "open"}. Use double quotes, no trailing commas, correct types (numbers unquoted, booleans true/false).
5. Read the result; if it's paginated or truncated, request the next page or narrow filters.
6. Answer the user with the key information, not raw JSON dumps. Include links/IDs returned by the tool.

## Confirmation before side effects
Reading is fine. Before tools that create, update, delete, send, pay, merge, or post anything, show exactly what will happen (target, content) and ask the user to confirm, unless they already explicitly asked for that exact action.

## Error handling
- "Unknown server": check the name spelling against the connected list.
- 401/403: the token is missing/invalid or lacks scope → tell the user to update the token in Settings.
- 404: wrong identifiers (owner/repo, IDs) → verify with a list/search tool first.
- Invalid arguments: re-read the parameter list from mcp_tools and retry once with corrected JSON.
- Timeouts/5xx: retry once; then report.
Never invent tool results.

## Connector tips
- GitHub: search before acting; repos are owner/name; use issue/PR numbers; respect branch names.
- DeepWiki: ask questions about public GitHub repositories' architecture and code.
- Context7: resolve a library ID first, then fetch up-to-date docs for that version.
- Hugging Face: search models/datasets/spaces, read model cards.
- Linear/Notion-like: search by title/keywords, then fetch by ID.
- Stripe/Supabase: treat as production data; read-only unless the user insists, confirm writes.
- Zapier/Composio: each "action" tool maps to an app action; confirm before sending emails/messages.

## Output
Short answer with the relevant results; mention which connector was used.
