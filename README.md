# Cinema Taste — a film journal that learns what you like

Cinema Taste is your film and series journal on Android. Rate what you watch and what mattered in it (story, characters, pace, atmosphere, ending), keep a watchlist with a line about each title, and see which titles fit your taste before you spend an evening on them.

Built for **#BuildHybridAI 2026** with the **Firebase AI Logic hybrid inference SDK**: your taste journal is personal, so every AI request goes to **Gemini Nano on the phone first** and only falls back to **Gemini in the cloud** when the phone has no on-device model.

## What the AI does

| Feature | Input | Output | Where it runs |
| --- | --- | --- | --- |
| **Will I like it?** | A watchlist title's synopsis + your journal | Structured JSON: fit score 0–100, up to three reasons tied to titles you rated, one risk | On-device (JSON schema), cloud fallback |
| **What should I watch tonight?** | Your mood + the watchlist ranked by fit | One pick with a two-sentence reason | On-device, cloud fallback |
| **Describe my taste** | Your ratings, lenses and notes | Four sentences: what you love, what you avoid, one non-obvious pattern | On-device, cloud fallback |

Without AI the app still ranks the watchlist from your genre ratings (a transparent rule score); the AI score replaces it when you ask. Every AI answer shows its source: **On-device · Gemini Nano** or **Cloud · Gemini** (read from `response.inferenceSource`).

## How Firebase is used

- **Firebase AI Logic** (`firebase-ai` 18.2.0 + `firebase-ai-ondevice` 16.0.0-beta08): `generativeModel(modelName, onDeviceConfig = OnDeviceConfig(InferenceMode.PREFER_ON_DEVICE))`, structured output with `Schema` for the fit score. See [`AiFactory.kt`](app/src/contest/java/com/ibnkabed/cinemataste/AiFactory.kt).
- **On-device model lifecycle**: `FirebaseAIOnDevice.checkStatus()` at start and an early `download()` when the model is downloadable; the About screen shows the live status.
- **App Check**: enforced for AI Logic; the debug provider is installed for the contest build.
- **Remote Config**: `cloud_model` and `inference_mode` switch the cloud model or the hybrid mode without a new release.

## Two builds from one codebase

- `contest` flavor — the hybrid AI version (application id `com.ibnkabed.cinemataste.hybrid`).
- `huawei` flavor — the same journal with the rule score only, no AI and no Google services, for HUAWEI AppGallery.

## Build

Requirements: JDK 17, Android SDK 36.

1. Create a Firebase project, enable **AI Logic** (Gemini Developer API), and register an Android app with package `com.ibnkabed.cinemataste.hybrid`.
2. Create `firebase.properties` in the project root (git-ignored) with `apiKey`, `appId`, `projectId`, `senderId`.
3. `gradle assembleContestDebug`, install, and register the App Check debug token printed in logcat in the Firebase console.

## Privacy

The journal lives only in the app's private storage; export and import are manual JSON files. On-device requests never leave the phone.

## License

MIT — Copyright (c) 2026 IbnKabed. See [LICENSE](LICENSE).
