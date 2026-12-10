# JAADU Super AI v0.5 — PC Brain Foundation

This branch starts the new PC + Android architecture. It does not modify the v0.4 branch.

## Current implementation
- FastAPI PC brain service.
- Ollama local model adapter using the Ollama chat API.
- SQLite conversation persistence.
- Health and installed-model endpoints.
- Automated storage tests.

## PC prerequisites
- Windows 10
- Python 3.11
- Ollama for Windows
- A compact quantized model compatible with the PC's available RAM/CPU.

The previously described PC (Core i5, 16 GB RAM, integrated graphics, 256 GB SSD) should start with a small 3B-class quantized model. Actual speed depends on the exact CPU and model quantization. Do not download large models until storage and RAM are checked.

## Run
1. Install Python 3.11 and Ollama.
2. In Ollama, download a compatible small model (initial default: `qwen2.5:3b`).
3. Run `START-JAADU-PC.bat`.
4. Open `http://127.0.0.1:8765/api/health`.
5. Chat API: POST `/api/chat` with JSON such as:
   `{"message":"Namaste JAADU","language":"hi"}`

## Security status
The v0.5 foundation binds only to 127.0.0.1. It is intentionally not exposed to Wi-Fi or the public internet yet. Authenticated pairing and private remote connectivity are later phases. Do not change the host to 0.0.0.0 or expose Ollama's port publicly.

## Not implemented yet
No Android-to-PC pairing, remote connectivity, voice identity, wake word, agent tools, web search, vision, image generation, or device automation is claimed complete yet.
