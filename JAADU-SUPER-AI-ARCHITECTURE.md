# JAADU Super AI — Architecture Blueprint (v0.5)

## Product goal
JAADU is a personal, Hindi/English AI system with a Windows PC brain and Android companion. It should work offline by default, use online services only when enabled/approved, and remain modular so models and capabilities can be replaced without rewriting the apps.

## User-approved capability scope
- Natural conversation, context-aware answers, reasoning and decision support.
- Persistent conversation history and long-term memory with user controls.
- Hindi and English voice input/output; wake-word support with explicit microphone permission and visible foreground operation.
- Vision: analyze user-selected photos and, later, video/screen input where supported.
- Coding, debugging, research, planning, document and spreadsheet assistance.
- Image generation as a replaceable creative module; local generation depends on GPU/RAM and may be unavailable on the current PC.
- Specialist agents coordinated by a main JAADU Commander.
- Browser, files, email and device actions only through permissioned tools; ask before sending, deleting, purchasing, or other sensitive actions.
- Secure PC/mobile pairing, remote access, and a limited on-device offline fallback.
- Versioned upgrades, backups, compatibility checks and automated tests.

## Important capability boundary
The first PC described by the user is Windows 10, Intel Core i5, 16 GB RAM, integrated graphics and 256 GB SSD. This is suitable for a compact quantized local language model, not a promise of GPT-6-class speed or local image/video generation. Larger models and creative workloads can be added later or run on stronger hardware. A local model is the default brain; web search is an optional tool, not a substitute for reasoning.

## Architecture
1. Android client: Kotlin app, chat/voice UI, local cache and small offline fallback.
2. Windows PC service: JAADU API, model router, memory store, agent coordinator and tool permission layer.
3. Local inference: Ollama-compatible provider interface; model is configurable and replaceable.
4. Memory: SQLite first; later semantic retrieval/vector index behind a stable interface.
5. Connectivity: local network first; remote private network (e.g. Tailscale/WireGuard) after authenticated pairing. Never expose the raw model server publicly.
6. Optional online tools: search and external integrations are opt-in and must disclose when they are used.
7. Creative/vision providers: separate interfaces so local or connected providers can be added independently.

## Delivery plan
- Phase 1 (v0.5): PC brain foundation — API, Ollama chat adapter, SQLite conversation history, health/model endpoints, tests.
- Phase 2: Windows desktop tray/dashboard, first-run setup, model download/check, secure pairing.
- Phase 3: Android app connects to PC brain; local/remote mode and connection status.
- Phase 4: memory retrieval, user profile/memory controls, context management.
- Phase 5: voice, wake-word and owner authentication (voice is not sole authorization for sensitive actions).
- Phase 6: Commander and specialist agents; permissioned tools.
- Phase 7: vision, documents, coding, research and creative providers.
- Phase 8: offline mobile fallback, synchronization, backup/restore and upgrade manager.
- Phase 9: full end-to-end, security, privacy and performance testing.

## Non-negotiable safety and privacy
- Offline-first; no mandatory paid API key.
- No silent recording or hidden device control.
- Sensitive actions require confirmation; voice identity alone is not sufficient.
- Remote access must use authenticated encrypted connectivity.
- Keep v0.3, v0.4 and the main branch unchanged; all work is on a versioned branch.
- Do not claim a capability is complete until implemented and tested.
