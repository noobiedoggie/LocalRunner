---
name: javascript-typescript
description: JavaScript and TypeScript for Node, browsers, React and tooling.
triggers: javascript, typescript, node.js, nodejs, npm, react, vue, svelte, next.js, nextjs, express, deno, bun, .ts, .js, async await, promise
---
# JavaScript and TypeScript

## Defaults
Modern ES2022+, ES modules, `const` by default, `let` when reassigned, never `var`. TypeScript with `strict: true`. Node LTS. Package manager: npm (or what the project uses).

## Idioms
- Async: `async/await` with try/catch; `Promise.all` for parallel independent work; `Promise.allSettled` when some may fail; never forget `await` (common bug).
- Equality: `===`. Nullish: `??` and optional chaining `?.`.
- Arrays: map/filter/reduce/find/some/every; `structuredClone` for deep copy; spread for shallow copy.
- Objects: destructuring with defaults; `Object.entries/fromEntries`.
- Strings: template literals; `Intl.NumberFormat`/`Intl.DateTimeFormat` for display.
- Errors: throw `Error` objects (with `cause`), not strings.
- Modules: named exports for libraries.

## TypeScript
- Prefer `type`/`interface` for shapes, unions over enums (`type Status = "idle" | "loading"`).
- Narrow with type guards, discriminated unions, `satisfies` for config objects.
- Avoid `any`; use `unknown` + narrowing at boundaries; validate external data with zod or similar.
- Generics with constraints (`<T extends object>`).
- Utility types: Partial, Pick, Omit, Record, ReturnType, Awaited.

## Node
- `fs/promises`, `path.join`, `process.env` with validation, `node:` prefix for built-ins.
- HTTP servers: Express/Fastify/Hono; validate input, central error handler, CORS configured explicitly.
- Never `eval` user input; use `child_process.execFile` with args array, not `exec` with strings.

## React
- Function components + hooks. State minimal; derive values instead of syncing state.
- `useEffect` only for syncing with external systems; include all dependencies; cleanup subscriptions.
- Keys stable and unique (not array index for dynamic lists).
- Lift state up or use context sparingly; server data with a fetching library (React Query/SWR) or framework loaders.
- Accessibility: semantic elements, labels, alt text, keyboard focus.

## Browser
`fetch` with `AbortController` timeouts, check `res.ok`; DOM via `querySelector`, event delegation; avoid layout thrashing.

## Testing and tooling
Vitest/Jest, Testing Library, Playwright for e2e. ESLint + Prettier. Vite for bundling.

## Run it
For pure logic (no DOM/Node APIs), you can execute snippets with run_js to verify outputs before answering.

## Output
Complete file(s) with imports, typed where TS, plus install/run commands (`npm i ...`, `npx tsx file.ts`, `npm run dev`).
