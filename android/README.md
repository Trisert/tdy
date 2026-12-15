# Tdy for Android

Tdy is an offline Android keyboard (IME) with on-device dictation, forked from **Hex for
Android** by Anomaly (MIT, Copyright (c) 2026 Christopher Langton). The full upstream
Android specification is kept unmodified in [`README.hex.md`](README.hex.md) and applies to
the shared keyboard, languages, Whisper/Parakeet engines, privacy and tests.

## Tdy changes

- applicationId `dev.tdy`, label **Tdy**; visible UI strings rebranded to Tdy (setup,
  keyboard, settings, diagnostics, notifications, feedback, signature, words metadata).
  Internal package `ly.anoma.hex`, class names (`HexKeyboard`, `HexSettings`, `HexTheme`),
  styles and the `hex-words` format/MIME keep Hex's names for merge compatibility.
- **Minimal palette** close to Hex: neutral light/dark surfaces (`page`, `sheet`, `key`,
  `modifier`, `rule`) with Harbor dawn night ink `#0F1A30`, light inverted actions in dark
  mode, and a restrained rose `accent_text` (`#8C5D60` light / `#D9AB9E` dark).
- **T + voice-wave adaptive icon**: white rounded T with a three-bar waveform stem on a
  flat `#0F1A30` background (`tdy_launcher_foreground.xml`, `tdy_launcher_mono.xml`,
  `ic_launcher_background.xml`); `tdy_mark.xml`/`tdy_mark_mono.xml` use the same mark in
  the header, quick tile, strip and voice bar. No Penrose triangle (that shape reads as
  Google Drive).
- **Cohere Transcribe 2.0 Nano** (Italian) via CrispASR/ggml:
  - `src/main/cpp/crisp_bridge.c` → `libcrispbridge.so` (JNI; `dlopen`s the prebuilt
    engine from app-private storage; `check-imports.cmake` allows `dlopen` only for it)
  - `src/main/assets/engine/fast/*.so` (5 prebuilt arm64 libraries)
  - `speech/CrispEngine.kt`, `speech/ModelStore.kt` (`ModelStore.cohere`),
    `speech/SpeechRouting.kt` (`Engine.Cohere`), `speech/Whisper.kt` (`openCohere`,
    `decodeCohere`) and Settings › Dictation's Cohere model row (with live progress bar).
  - The 504 MB GGUF is downloaded on demand (SHA-256 verified) or placed in the app's
    `no_backup/cohere-transcribe-2-nano-<sha256>.gguf`; Italian dictations use Cohere when
    ready and fall back to Hex's Whisper otherwise. On Italian phones setup downloads
    Cohere (504 MB, correct progress size) instead of Hex's 190 MB Whisper model; model
    strings and translations use the model's real size.

## Build

```sh
export JAVA_HOME=/home/nicola/.local/share/jdk/jdk-21.0.13.1+2
export PATH=$JAVA_HOME/bin:$PATH
./gradlew assembleDebug --console=plain
./gradlew testDebugUnitTest --console=plain
```

## Attribution

Tdy is a fork of **Hex** by Anomaly — upstream project:
https://github.com/anomalyco/hex — MIT License, Copyright (c) 2026 Christopher Langton.
See `../LICENSE`, `../THIRD_PARTY_NOTICES.md`, `../README.hex.md` and `README.hex.md`.
