---
name: api-design
description: Design and document REST/HTTP APIs, webhooks and integrations.
triggers: api design, rest api, endpoint, openapi, swagger, webhook, graphql, http status, api versioning, json api, call an api, integrate an api
---
# API design and integration

## Resource design (REST)
- Nouns, plural: `/users`, `/users/{id}`, `/users/{id}/orders`. Max ~2 levels of nesting.
- Methods: GET read (safe), POST create/action, PUT replace (idempotent), PATCH partial update, DELETE remove (idempotent).
- Filtering/sorting/pagination via query: `?status=active&sort=-created_at&limit=50&cursor=abc`.
- Cursor pagination for large/changing data; return `next_cursor`.
- Consistent naming (snake_case or camelCase, pick one), ISO-8601 UTC timestamps, IDs as strings.
- Versioning: `/v1/` in path or header; never break v1 silently (additive changes only).

## Status codes
200 OK, 201 Created (+ Location), 202 Accepted (async), 204 No Content, 400 validation error, 401 not authenticated, 403 not allowed, 404 not found, 409 conflict, 412 precondition failed, 422 semantic validation, 429 rate limited (+ Retry-After), 500 server error, 503 unavailable.

## Errors
Same shape everywhere:
`{"error": {"code": "invalid_email", "message": "Email is not valid", "field": "email", "request_id": "..."}}`
Messages for developers, codes for programs. Never leak stack traces or internals.

## Security
HTTPS only. Auth: OAuth 2.0 / OIDC for user delegation, API keys for server-to-server (sent in headers, never URLs), short-lived tokens. Authorization check on every object (prevent IDOR/BOLA). Validate and limit input sizes. Rate limit per key/user/IP. CORS allowlist. Idempotency-Key header for POSTs that create payments/orders.

## Webhooks
Sign payloads (HMAC SHA-256 with a secret, include timestamp to block replays), retry with exponential backoff, events have IDs for deduplication, receivers respond 2xx fast and process async.

## Documentation
OpenAPI 3 spec: paths, schemas, examples, error responses, auth. For each endpoint: purpose, request example, response example, errors, rate limits.

## Consuming an API (client side)
1. Read auth method, base URL, rate limits.
2. Set timeouts, retries with backoff on 429/5xx only, respect Retry-After.
3. Handle pagination fully.
4. Validate responses; don't assume fields exist.
5. Keep keys in env vars / secret storage, never in client apps or repos.
6. Log request IDs for support.
Give curl examples: `curl -sS -H "Authorization: Bearer $TOKEN" "https://api.example.com/v1/items?limit=10"`.

## GraphQL notes
Schema-first, avoid N+1 with dataloaders, depth/complexity limits, persisted queries for public clients.

## Output
Endpoint table (Method | Path | Purpose | Auth), then request/response JSON examples, then error model. For integration help: working code with error handling.
