# Silly Tavern for Android

A native Android (Kotlin + Jetpack Compose + Material 3) roleplay client inspired by [SillyTavern](https://github.com/SillyTavern/SillyTavern) — designed with a calm, uncluttered mobile UI while preserving SillyTavern's core roleplay features behind progressive disclosure.

## Features

- **Clean, Animated Mobile UI**: 3-tab navigation (`Chats`, `Library`, `Settings`), Dark / AMOLED / Light / System themes, Material You dynamic color, Bubbles & Flat (Novel) chat layouts, and spring-physics transitions.
- **Skippable Setup Guide**: Quick 3-step onboarding walkthrough (with tips for OpenRouter, NanoGPT, Gemini, OpenAI, Claude, DeepSeek, Ollama, LM Studio, and KoboldCpp).
- **Rich Chat Engine**:
  - Live SSE streaming + Stop, Swipes (`< 1/N >` buttons & horizontal swipe gestures), Regenerate, Continue, Impersonate (`{{user}}`), Empty-send nudge, Narrator messages, and slash commands (`/sys`, `/comment`, `/note`, `/continue`, `/impersonate`, `/regen`, `/roll`, `/help`).
  - Zero-scroll 3×2 `+` quick-action menu in chat.
  - Edit, Copy, Branch chat from any message, Hide/Unhide from prompt, collapsible Thinking/Reasoning blocks, Author's Note, per-chat Persona lock, Scenario override, `.jsonl` chat import/export, Quick Samplers, and live **Prompt Inspector**.
- **SillyTavern Compatibility**:
  - Character Card V2/V3 PNG (`chara`/`ccv3`) & JSON import/export with embedded lorebooks.
  - World Info / Lorebooks with primary & secondary keys, selective logic, `/regex/i`, constant entries, recursive scanning, probability, token budgets, and depth positions.
  - Reorderable Prompt Manager with custom prompts, utility prompts, prefill, and macros (`{{char}}`, `{{user}}`, `{{persona}}`, `{{scenario}}`, `{{original}}`, `{{random}}`, `{{pick}}`, `{{roll}}`, etc.).
  - SillyTavern OpenAI Generation Preset `.json` import/export.
  - Group Chats (`Natural`, `List`, and `Manual` turn order).
- **Local On-Device Image Generation (Vulkan GPU + ARM64 CPU)**:
  - Powered natively by `stable-diffusion.cpp` (`arm64-v8a`, Vulkan compute shaders with cooperative matrix & dot-product acceleration + ARMv8.2 FP16/DotProd/I8MM CPU fallback), tuned for **Snapdragon 8 Gen 5 / Adreno GPU**.
  - **Automatic or Manual Choice**: generate automatically on every AI reply, every N replies, or on-demand via the Chat **Imagine** button, long-pressing any message (`Illustrate`), `/img [prompt]`, or **Generate Local Portrait** in the Character Editor.
  - **Built-in Model Manager**: 14 verified downloadable models across Fast Turbo (DreamShaper 8 LCM, SDXL Turbo Q8, DreamShaper XL v2.1 Turbo), Next-Gen DiT (Z-Image Turbo Q4_K/Q2_K), Anime (Counterfeit V2.5, Illustrious XL, Kohaku XL, Animagine XL), Photoreal (Realistic Vision V5.1, AbsoluteReality 1.8.1, Juggernaut XL v9), and Ultra-Light GGUF — plus custom `.gguf`/`.safetensors` file import and custom URL downloads.
- **Browse Online & Multi-Server Import**:
  - **All Sources** unified parallel search across **Chub.ai** (Characters, Lorebooks & Presets), **WyvernChat** (Characters & Lorebooks), **Pygmalion.chat**, **RisuRealm** (CharX V3 / PNG dynamic download), and **SillyTavern Official** presets — plus custom server URLs.
  - Live debounced search, tag/genre filters, exclude tags, token-size filters, clickable card tags, and recent search history.
  - Paste URLs from Chub.ai, Pygmalion.chat, RisuRealm, Perchance, JanitorAI/JannyAI, GitHub, or any direct `.png` / `.charx` / `.json`.
- **Extensions & Smart Roleplay Context Summarization**:
  - Rolling incremental **Story Memory** enabled by default (Smart Roleplay, Concise Narrative, or Bullet Chronicles) — tracks plot events, relationships, promises/inventory, and current scene across long chats, with optional dedicated summary API connection, freeze toggle, manual edit/rebuild, and World Info scanning.
  - Built-in **Quick Replies**, **Regex Scripts**, and toggleable **Roleplay Modules** (RP Immersion Guard, Scene Status Tracker, plus custom JSON modules).
- **AI Creator**:
  - Let your connected AI generate Characters, Lorebooks, Lore Entries, or Personas from an idea — or 1-tap **Auto-Generate**.
- **Full Backup & Restore**: One-tap `.zip` backup/restore of all local data.

## Build from Source

Requires JDK 17+ and Android SDK 35.

```bash
./gradlew :app:assembleRelease
```

The installable APK is written to `app/build/outputs/apk/release/app-release.apk`.

## License

Licensed under the [GNU Affero General Public License v3.0 (AGPL-3.0)](LICENSE).
