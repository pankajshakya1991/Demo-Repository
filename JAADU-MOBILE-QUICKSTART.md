# JAADU Mobile v0.6 — Quick Start

## First launch
The current debug APK targets 64-bit ARM Android devices (arm64-v8a).

1. Install the APK and open JAADU.
2. Create and confirm a 6–12 digit owner PIN. Keep it safe; resetting it currently requires clearing app data, which also removes local models and saved history. On supported phones with enrolled biometrics, use PHONE BIOMETRIC at login; the JAADU PIN remains the fallback.
3. Use the LANG button to choose Hindi, English (India), or automatic/device-default speech input.

## Local text AI
1. Tap GET MODEL. The app opens the official Gemma 3-1B LiteRT-LM model page.
2. Accept Google's Gemma terms and download the .litertlm model file (about 584 MB).
3. Return to JAADU, tap IMPORT, and select the downloaded file.
4. Once loaded, local text chat runs on-device without a paid API key.

## Online image creation
1. Tap IMAGE LAB to open the external Gemini image-creation workspace.
2. Sign in with the provider if asked and enter your image prompt there.
3. This uses the online provider; it is not generated offline or directly inside JAADU.

## Optional image understanding
1. Tap GET VISION to open the Gemma 3n multimodal model page.
2. Accept the model terms and download its .litertlm file (about 3.66 GB).
3. Import it. The compact text model is replaced while this model is active; import the text model again to switch back.
4. Tap VISION, enter a question in the message field if desired, and choose an image.
5. Vision requires a compatible GPU backend and sufficient device memory. The app falls back to text-only mode if vision cannot initialize.

## Offline wake word
1. Tap GET WAKE once while online. JAADU downloads the small sherpa-onnx keyword model files and verifies their SHA-256 checksums.
2. Tap WAKE OFF to turn Wake Mode ON.
3. Grant microphone and notification permissions. Android shows an ongoing notification while the microphone is used.
4. Say “Hey JAADU” or “Hey JADU”. The wake detector runs locally; speech recognition then uses Android on-device recognition when available.
5. Turn Wake Mode OFF in the app or tap STOP in its notification.

Wake Mode is never started automatically at boot. Battery use and detection sensitivity must be checked on the target phone.

## Privacy and access
- Owner history is encrypted using an Android Keystore AES-GCM key.
- Owner PINs are stored as salted PBKDF2 hashes, not as plain text.
- Guest mode uses a quiz and does not read or save owner chat history.
- Tap AGENTS to view Head, Planner, Developer, Research, Memory, Vision, Device, and Wake modules. Tap COLLAB to run Planner, Developer, Research, and Memory passes sequentially, then have Head Agent synthesize them. Specialist LLM roles share the same local model; COLLAB takes longer than a normal chat.
- Phone actions such as opening the camera, dialer, Wi-Fi, Bluetooth, Settings, or Maps require a native confirmation dialog.

## Current limitations
- Android speech fallback may require internet if on-device recognition or language data is unavailable.
- IMAGE LAB opens an online Gemini image-creation workspace in the browser. It requires internet and provider sign-in; image generation is not offline or embedded in JAADU yet.
- Android phone biometrics can unlock JAADU; speaker-identity voice verification is not implemented. Full autonomous tool-calling/parallel agent orchestration is not yet complete.
- Wake-word sensitivity, vision performance, battery usage, and thermal behavior require physical-device testing.
- Model files are downloaded separately and are not bundled into the APK.
