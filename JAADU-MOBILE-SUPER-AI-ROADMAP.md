# JAADU Mobile Super AI v0.6

## Mobile-first rule
Complete the Android APK first. Windows PC app, PC brain and PC remote connectivity are explicitly postponed.

## v0.5 work in this branch
- Separate branch from the frozen v0.4 mobile version.
- LiteRT-LM Android runtime integration.
- Local model import using Android's document picker; model is copied into private app storage.
- Model bundle signature and minimum file-size validation.
- Local inference through LiteRT-LM (CPU backend for broad compatibility).
- Model-powered conversation instead of hard-coded generic answer templates.
- Recent conversation context restored into a new local model session from the app's saved chat history.
- Hindi/English Android text-to-speech and system speech recognition retained.
- Local date/time and explicit web-search actions remain simple phone tools.
- Model status and RAM recommendation displayed in the app.

## Initial model
Recommended first test model: `litert-community/Gemma3-1B-IT`, file `gemma3-1b-it-int4.litertlm` (about 584 MB). The model repository is gated: users must sign in to Hugging Face and accept the Gemma terms before downloading. The app does not silently fetch or redistribute model weights. The user downloads the model and imports the file into JAADU.

Model card: https://huggingface.co/litert-community/Gemma3-1B-IT
LiteRT-LM Android guide: https://ai.google.dev/edge/litert-lm/android

The published model allowlist lists 6 GB minimum device memory for this 1B model. Actual speed and reliability depend on phone chipset, RAM, Android version and available storage. A compatible model file is not included in the APK.

## Added in the current mobile work increment
- First-run owner PIN setup with confirmation; PBKDF2-HMAC-SHA256 salted hash stored locally, never the raw PIN. Optional Android biometric sign-in is available when the device has an enrolled biometric; the JAADU PIN remains the fallback.
- Owner conversation history is encrypted with AES-GCM using an Android Keystore key; guest mode cannot read or write the owner's encrypted history. Existing WebView local history is migrated on owner unlock.
- Failed owner PIN attempts are rate-limited; five failures trigger a temporary lockout.
- Quiz-gated limited guest session; guest mode does not load or save the owner's chat history, resets the live model conversation context on role changes, and cannot import/change models or use phone controls.
- WebView navigation is restricted to bundled local assets; external HTTP(S) links open outside the privileged WebView.
- Allowlisted Android actions (camera, dialer, Wi-Fi, Bluetooth, Settings, Maps) require an explicit native confirmation dialog.
- Prefer Android on-device speech recognition when the device supports it; otherwise the app warns that the fallback speech service may require internet.
- Optional image understanding path: import a Gemma 3n `.litertlm` model, enable the LiteRT-LM GPU vision backend, select an image, downsample it to 1024px and send it to the local model. The compact Gemma 3-1B model remains text-only. This path still needs CI and physical-device validation.
- Offline wake-word path: sherpa-onnx keyword spotting for “Hey JAADU”, a checksum-verified small English KWS model downloaded separately, explicit owner-only start/stop controls, and a visible microphone foreground-service notification. Wake detection hands off to speech recognition and pauses KWS while the command is captured. This needs CI and real-device battery/sensitivity testing.
- Role-based agent registry: Head, Planner, Developer, Research, Memory, and Vision profiles route through isolated conversations on the shared local model; Device and Wake are native specialist modules. The UI exposes the registry and explicitly identifies that LLM roles share one model rather than being separate model downloads.
- Explicit COLLAB pipeline: Planner, Developer, Research, and Memory specialist passes run sequentially on the shared model; the Head Agent synthesizes their reports. This is role-based collaboration, not parallel independent models.
- IMAGE LAB opens an online image-creation provider in the external browser. This is an online handoff and is not an embedded/offline image-generation engine.
- CI workflow now checks embedded JavaScript syntax and AndroidManifest XML before building the APK.

These items are code-integrated but still require successful CI and on-device verification before being called fully tested.

## Remaining mobile-only work
1. Resumable, checksum-verified model download manager; keep model weights separate from the APK.
2. Physical-device validation of wake-word sensitivity, battery use, and Android/OEM background restrictions; the user-started foreground service and offline keyword-spotting integration are now in code.
3. Offline voice availability checks and device speech fallback testing; Hindi, English (India), and automatic/device-default input language selection are now wired into the app.
4. Long-term semantic memory, editable memory controls, and encrypted backup/export/restore. Current conversation history is AES-GCM encrypted in Android Keystore.
5. Deeper tool invocation, shared agent state, and adaptive multi-step collaboration. The current COLLAB mode runs specialist prompts sequentially on one model; sensitive actions remain behind native confirmation.
6. Physical-device validation of Gemma 3n vision, text inference, memory use, thermal behavior and battery usage.
7. A native pluggable image-generation provider and optional on-device diffusion model. The current IMAGE LAB is an external online handoff only.
8. Expand safe Android actions only where Android supports them and permissions/confirmation are appropriate.
9. Optional speaker-identity voice verification. Android device biometrics and JAADU PIN are available; voice biometrics are not implemented.
10. Privacy settings, accessibility, crash recovery, and full end-to-end regression testing.

## Not included / not claimed complete
- No GPT-6 weights or proprietary OpenAI internals.
- No guarantee of GPT-6-level capability on a phone.
- Wake-word mode is implemented as an explicit user-started foreground microphone service; real-device battery and sensitivity testing is still required.
- Android SpeechRecognizer may use a device speech service and may require network depending on the installed service.
- No speaker-identity voice biometric verification yet.
- No autonomous device control or embedded image-generation engine; online image creation opens an external provider. Live web research is a browser handoff, not in-app source synthesis.
- PC app, PC model hosting and PC/mobile remote pairing are postponed.

## Build
GitHub Actions workflow: `.github/workflows/android-apk.yml`
Branch: `jaadu-mobile-super-ai-v0.5`
