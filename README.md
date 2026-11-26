<div align="center">

# 🎙️ tinyasr verifier

**Offline, on-device speech-to-text for Android — Google-ASR-style live experience.**

Built on the [tinyasr](https://github.com/ampl0/tinyasr) Zipformer RNN-T engine + Silero VAD. Everything runs **on the phone** — no account, no network, nothing uploaded.

![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84) ![ABI](https://img.shields.io/badge/ABI-arm64--v8a-blue) ![TTS](https://img.shields.io/badge/STT-offline-brightgreen) ![License](https://img.shields.io/badge/license-MIT-green)

</div>

## What it does

- **Live mic** — real-time captions while you speak. Smooth, stable text that fills in (no blinking), like Google's speech-to-text.
- **Live from file** — plays a loaded audio file in real time and streams the words as they're recognized.
- **Dictation keyboard (IME)** — a keyboard you can select in Settings, then use in **any text box** (chat, notes, search…). **Hold the mic to talk**; words appear live in the field and commit as they stabilize.
- **Verify (auto languages)** — runs a recording against every language in the pack to diagnose *why* a transcript is empty (usually a language mismatch).

## Languages

Works with the tinyasr language packs (`.tzf`): e.g. `en`, `fa` (Farsi), `es`, `ru`, `uk`, `uz`, `km` … The app **auto-detects** by default and lets you pin a specific language. Verified output for English **and** Farsi.

## Build

```bash
bash scripts/build_release.sh
# -> app/build/outputs/apk/release/app-release.apk  (signed)
```

Requires Android SDK (`platforms;android-34`, `build-tools;34.0.0`, `ndk;26.1.10909125`) and Gradle 8.7.

Signing (release) uses `release.keystore` in the project parent (or env `TINYASR_KEYSTORE` / `TINYASR_STORE_PW` / `TINYASR_KEY_ALIAS` / `TINYASR_KEY_PW`).

## Use on a phone

1. Install the APK.
2. Open the app → **PICK MODEL (.TZF)** → choose e.g. `en.tzf` (or `fa.tzf` for Farsi).
3. **PICK AUDIO** → for the file-live test.
4. **LIVE MIC** → tap, speak, watch words appear. **LIVE FROM FILE** → watch the file transcribe live.
5. For dictation anywhere: Settings → System → Languages & input → Keyboards → enable **tinyasr live**. When a text field is focused, switch to this keyboard, **hold the mic**, talk, release.

## Language tips

- English is the *shared block* of every pack. For non-English, pin the language (e.g. `fa`) or keep `auto` — auto picks the surest language, but a short/unclear clip may drift to English.
- Speak a full sentence (≥ ~1.5 s) for the engine to emit text.

## Notes

- `arm64-v8a` only.
- The dictation IME needs a real phone (a headless test rig has no microphone/keyboard focus).
- The app is a verifier/demo; see the main [tinyasr](https://github.com/ampl0/tinyasr) project for the production app.
