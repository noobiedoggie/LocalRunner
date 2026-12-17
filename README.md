# LocalRunner

Android app that runs **Qwen3.5-9B** fully on the phone, with 62 skills that load only when needed, on-demand image generation, web tools and MCP connectors.

## Install
Download `LocalRunner.apk` from the [latest release](../../releases/tag/latest) (built by GitHub Actions on every push). Requires an arm64 phone with Android 10+ and ideally 12 GB RAM.

On first start open Settings and download:
- **Qwen3.5-9B · Q4_0** (5.4 GB), or import any `.gguf` you already have.
- **SDXS 512 · Image** (0.7 GB), optional; only loaded when the model calls `generate_image`.

## How it works
- `llama.cpp` (JNI, CPU variant picked at runtime, KleidiAI) runs the model. The system prompt is prefilled once and cached to disk, so new chats start instantly.
- Skills live in `app/src/main/assets/skills/*.md`. Only their names and one-line descriptions are in the prompt; the model calls `load_skill` to read a full playbook.
- Tools: `load_skill`, `web_search`, `web_fetch`, `run_js` (sandboxed WebView), `generate_image` (stable-diffusion.cpp, 1 step), `mcp_tools` / `mcp_call` (Streamable HTTP MCP servers, with optional token).
- Connectors: tap one and sign in on the service's own page (MCP OAuth: discovery, dynamic client registration, PKCE, `localhost` redirect). Services without self-registration (GitHub) take a token; Zapier and Composio take your personal MCP link. Any other MCP server can be added by URL.
- Chats are saved on the phone (drawer on the left). Reopening one replays its latest turns into the model when you write again.

## Signing
Without secrets, CI signs with a throwaway debug key, so each new build has to be installed fresh (uninstalling deletes downloaded models). For updatable builds add repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Credits
Brand logos: [Simple Icons](https://simpleicons.org) (CC0; trademarks belong to their owners). UI icons: [Lucide](https://lucide.dev) (ISC). Fonts: Inter and Source Serif 4 (SIL Open Font License).
