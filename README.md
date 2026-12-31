# LocalRunner

Android app that runs **Qwen3.5-9B** or **Qwen4-35B-A3B** fully on the phone, with 62 skills that load only when needed, on-demand image generation, web tools and MCP connectors.

## Install
Download `LocalRunner.apk` from the [latest release](../../releases/tag/latest) (built by GitHub Actions on every push). Requires an arm64 phone with Android 10+ and ideally 12 GB RAM.

On first start open Settings and download:
- **Qwen3.5-9B · Q4_0** (5.4 GB), or import any `.gguf` you already have.
- **Qwen4-35B-A3B · 2-bit** (23 GB, two parts), optional, for 12 GB RAM phones. Only 3B of its 35B weights work per word, so it writes about as fast as the 9B. Part 2 is the n-gram lookup table, read row by row from storage, so it needs storage but little RAM. Pick it with "Use".
- Picture makers, optional, only loaded when the model calls `generate_image` (pick one under Settings → Pictures):
  - **Quick sketch** (SDXS, 0.7 GB): a 512×512 picture in seconds.
  - **FLUX.2 klein** (4B, 5.3 GB with its Qwen3-4B text encoder): photo quality and readable text in pictures. Measured on 4 CPU cores: 263 s and 4.4 GB of RAM per 512×512 picture.

## How it works
- Models download over 6 connections at once in 16 MB pieces (a foreground service, so it keeps going with the screen off), resume after a lost connection or a restart, and show speed and time left. Measured: 6.3× faster than one connection.
- `llama.cpp` (JNI, CPU variant picked at runtime, KleidiAI) runs the model. The system prompt (~1.1k tokens) is read once, with a progress %, and cached to disk; the date is appended after the cache so it stays valid, and new chats start instantly.
- Skills live in `app/src/main/assets/skills/*.md`. Only their names are in the prompt, and each message gets the skills its words match as a hint; the model calls `load_skill` to read a full playbook.
- Tools: `load_skill`, `web_search`, `web_fetch`, `run_js` (sandboxed WebView), `generate_image` (stable-diffusion.cpp), `create_file` / `make_zip` (files the AI makes show as cards with Open, Save to Downloads and Share; web pages, games and SVG drawings run inside the app), `mcp_tools` / `mcp_call` (Streamable HTTP MCP servers, with optional token).
- Connectors: tap one and sign in on the service's own page (MCP OAuth: discovery, dynamic client registration, PKCE, `localhost` redirect). Services without self-registration (GitHub) take a token; Zapier and Composio take your personal MCP link. Any other MCP server can be added by URL.
- Short task messages ("code me a snake game") get an extra line asking the model to first write itself a detailed prompt (goal, requirements, steps, output format, checks) in `<prompt>` tags; the app shows it as a foldable "Detailed prompt". Switch off in Settings.
- Chats are saved on the phone (drawer on the left). Reopening one replays its latest turns into the model when you write again.
- Effort chip next to Think deeper: Low, Medium, High or Persistent. Online models with effort levels get it natively; every model also gets a short instruction. Persistent works at high effort, then has the AI check its answer against the request and improve it, up to 3 rounds, until it finds nothing left to fix.
- Online AI (Settings → Online AI): paste your own key for Google AI Studio, Groq, OpenRouter, OpenAI, Mistral, DeepSeek, Cerebras, xAI or NVIDIA NIM and chat with their models instead of the phone's. Tap the model name at the top of the chat to pick any model of any saved key (or the phone's AI) from one searchable list. Same tools and skills, through each provider's own tool calling (models without it get the phone model's tool format as text); the model list comes from the provider. Keys stay in the app's private storage. The phone model is unloaded while an online AI is in use.

## Windows app
Download `LocalRunner-Setup.exe` from the [desktop release](../../releases/tag/desktop) and run it (no admin needed). It is not code-signed, so Windows may show "Windows protected your PC": click **More info → Run anyway**.

On first start pick an AI; it downloads over 6 connections and resumes if interrupted:
- **Qwen4 35B** (36 GB, 4-bit) for PCs with 32 GB RAM or more.
- **Qwen4 35B compact** (23 GB, 2-bit) for 16 GB RAM.
- **Qwen3.5 9B** (5.7 GB) for anything else.

Optional picture makers (Settings → Pictures), run by stable-diffusion.cpp (Vulkan) at 1024×1024:
- **Z-Image Turbo** (9.4 GB): the best pictures, photo realism and text.
- **FLUX.2 klein 4B** (7.1 GB): the fastest; shares its text encoder with Z-Image Turbo.
- **FLUX.2 klein 9B** (11 GB): for graphics cards with 12 GB or more. FLUX non-commercial license.

The engine is llama.cpp's `llama-server` (CPU, plus Vulkan for any GPU), started by the app on `127.0.0.1` with a random key; `--fit` spreads the model between GPU and RAM. The AI can use the PC: run PowerShell commands, list, read and write files, create files (saved to `Documents\LocalRunner`), open files and links, search and read the web, and use MCP connectors. Commands, file writes and opening programs ask first (Run / Don't / Allow everything in this chat); turn that off in Settings → Safety. Skills are the same files as the phone's. Source: `desktop/` (Tauri 2), built by `.github/workflows/desktop.yml`.

## Signing
Without secrets, CI generates one key and keeps it in the Actions cache (`lr-signing-key-v1`), so each new APK installs over the previous one and the downloaded models stay. That cache is per branch and is dropped after 7 days without a build; for a key you control, add repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

## Credits
Brand logos: [Simple Icons](https://simpleicons.org) (CC0), [LobeHub Icons](https://github.com/lobehub/lobe-icons) (MIT) and [SVG Logos](https://github.com/gilbarbara/logos) (CC0); trademarks belong to their owners. UI icons: [Lucide](https://lucide.dev) (ISC). Liquid glass: [Kyant's backdrop](https://github.com/Kyant0/AndroidLiquidGlass) (Apache 2.0). Fonts: Inter and Source Serif 4 (SIL Open Font License).
