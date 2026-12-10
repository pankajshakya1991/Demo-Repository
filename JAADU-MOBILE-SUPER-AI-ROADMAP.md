# JAADU Mobile Super AI v0.5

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
- First-run owner PIN setup with confirmation; PBKDF2-HMAC-SHA256 salted hash stored locally, never the raw PIN.
- Owner conversation history is encrypted with AES-GCM using an Android Keystore key; guest mode cannot read or write the owner's encrypted history. Existing WebView local history is migrated on owner unlock.
- Failed owner PIN attempts are rate-limited; five failures trigger a temporary lockout.
- Quiz-gated limited guest session; guest mode does not load or save the owner's chat history, resets the live model conversation context on role changes, and cannot import/change models or use phone controls.
- WebView navigation is restricted to bundled local assets; external HTTP(S) links open outside the privileged WebView.
- Allowlisted Android actions (camera, dialer, Wi-Fi, Bluetooth, Settings, Maps) require an explicit native confirmation dialog.
- Prefer Android on-device speech recognition when the device supports it; otherwise the app warns that the fallback speech service may require internet.
- Optional image understanding path: import a Gemma 3n `.litertlm` model, enable the LiteRT-LM GPU vision backend, select an image, downsample it to 1024px and send it to the local model. The compact Gemma 3-1B model remains text-only. This path still needs CI and physical-device validation.
- CI workflow now checks embedded JavaScript syntax and AndroidManifest XML before building the APK.

These items are code-integrated but still require successful CI and on-device verification before being called fully tested.

## Android features to complete in later mobile-only increments
1. Model download manager with resumable download and verified checksums.
2. Wake-word listening through a user-started, visible microphone foreground service; respect Android permission and background-start restrictions.
3. Offline speech recognition option and language selection.
4. Native persistent memory store, user profile and memory controls.
5. Safe tool/agent registry, planning loop, and action confirmations.
6. Vision: image picker/camera input and compatible multimodal model support.
7. Image generation provider interface (device model and storage dependent).
8. Device actions through Android-supported intents/permissions; sensitive actions require confirmation.
9. Voice owner verification plus PIN fallback; voice alone must not authorize sensitive actions.
10. Privacy settings, backup/export/import, accessibility, performance and battery tests.

## Not included / not claimed complete
- No GPT-6 weights or proprietary OpenAI internals.
- No guarantee of GPT-6-level capability on a phone.
- No always-listening wake-word mode in this build.
- Android SpeechRecognizer may use a device speech service and may require network depending on the installed service.
- No voice biometric owner verification yet.
- No autonomous device control, browser automation, live internet research synthesis, vision model or image-generation engine yet.
- PC app, PC model hosting and PC/mobile remote pairing are postponed.

## Build
GitHub Actions workflow: `.github/workflows/android-apk.yml`
Branch: `jaadu-mobile-super-ai-v0.5`
