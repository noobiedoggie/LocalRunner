# LocalRunner

Android app that runs **Qwen3.5-9B** or **Qwen4-35B-A3B** fully on the phone, with 62 skills that load only when needed, on-demand image generation, web tools and MCP connectors.

## Install
Download `LocalRunner.apk` from the [latest release](../../releases/tag/latest) (built by GitHub Actions on every push). Requires an arm64 phone with Android 10+ and ideally 12 GB RAM.

On first start open Settings and download:
- **Qwen3.5-9B · Q4_0** (5.4 GB), or import any `.gguf` you already have.
- **Qwen4-35B-A3B · 2-bit** (23 GB, two parts), optional, for 12 GB RAM phones. Only 3B of its 35B weights work per word, so it writes about as fast as the 9B. Part 2 is the n-gram lookup table, read row by row from storage, so it needs storage but little RAM. Pick it with "Use".
- **SDXS 512 · Image** (0.7 GB), optional; only loaded when the model calls `generate_image`.

## How it works
- Models download over 6 connections at once in 16 MB pieces (a foreground service, so it keeps going with the screen off), resume after a lost connection or a restart, and show speed and time left. Measured: 6.3× faster than one connection.
- `llama.cpp` (JNI, CPU variant picked at runtime, KleidiAI) runs the model. The system prompt (~1.1k tokens) is read once, with a progress %, and cached to disk; the date is appended after the cache so it stays valid, and new chats start instantly.
- Skills live in `app/src/main/assets/skills/*.md`. Only their names are in the prompt, and each message gets the skills its words match as a hint; the model calls `load_skill` to read a full playbook.
- Tools: `load_skill`, `web_search`, `web_fetch`, `run_js` (sandboxed WebView), `generate_image` (stable-diffusion.cpp, 1 step), `create_file` / `make_zip` (files the AI makes show as cards with Open, Save to Downloads and Share; web pages, games and SVG drawings run inside the app), `mcp_tools` / `mcp_call` (Streamable HTTP MCP servers, with optional token).
- Connectors: tap one and sign in on the service's own page (MCP OAuth: discovery, dynamic client registration, PKCE, `localhost` redirect). Services without self-registration (GitHub) take a token; Zapier and Composio take your personal MCP link. Any other MCP server can be added by URL.
- Short task messages ("code me a snake game") get an extra line asking the model to first write itself a detailed prompt (goal, requirements, steps, output format, checks) in `<prompt>` tags; the app shows it as a foldable "Detailed prompt". Switch off in Settings.
- Chats are saved on the phone (drawer on the left). Reopening one replays its latest turns into the model when you write again.

## Windows app
Download `LocalRunner-Setup.exe` from the [desktop release](../../releases/tag/desktop) and run it (no admin needed). It is not code-signed, so Windows may show "Windows protected your PC": click **More info → Run anyway**.

On first start pick an AI; it downloads over 6 connections and resumes if interrupted:
- **Qwen4 35B** (36 GB, 4-bit) for PCs with 32 GB RAM or more.
- **Qwen4 35B compact** (23 GB, 2-bit) for 16 GB RAM.
- **Qwen3.5 9B** (5.7 GB) for anything else.

The engine is llama.cpp's `llama-server` (CPU, plus Vulkan for any GPU), started by the app on `127.0.0.1` with a random key; `--fit` spreads the model between GPU and RAM. The AI can use the PC: run PowerShell commands, list, read and write files, create files (saved to `Documents\LocalRunner`), open files and links, search and read the web, and use MCP connectors. Commands, file writes and opening programs ask first (Run / Don't / Allow everything in this chat); turn that off in Settings → Safety. Skills are the same files as the phone's. Source: `desktop/` (Tauri 2), built by `.github/workflows/desktop.yml`.

## Signing
Without secrets, CI generates one key and keeps it in the Actions cache (`lr-signing-key-v1`), so each new APK installs over the previous one and the downloaded models stay. That cache is per branch and is dropped after 7 days without a build; for a key you control, add repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Credits
Brand logos: [Simple Icons](https://simpleicons.org) (CC0; trademarks belong to their owners). UI icons: [Lucide](https://lucide.dev) (ISC). Fonts: Inter and Source Serif 4 (SIL Open Font License).
