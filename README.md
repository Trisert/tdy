# Tdy

**Tdy** is an offline Android keyboard (IME) with on-device dictation. It is a fork of
[Hex](https://github.com/anomalyco/hex) by Anomaly (MIT License, Copyright (c) 2026
Christopher Langton): Tdy keeps Hex's Android keyboard, languages, UI and on-device
Whisper/Parakeet engines, renames the app to Tdy, applies a black & white monochrome theme and the original Hex nested-hexagon mark with a T cutout inside, white on flat black `#000000`, and adds Italian
dictation on **Cohere Transcribe 2.0 Nano**
(run locally through CrispASR/ggml, no network at dictation time).

Hex is the upstream project and remains fully credited: its original code, design and
documentation are under the MIT License (`LICENSE`), with third-party notices in
`THIRD_PARTY_NOTICES.md`. The original upstream README is kept in `README.hex.md`, and the
full upstream Android specification in `android/README.hex.md`.

## What Tdy adds to Hex

- **Cohere Transcribe 2.0 Nano (Italian)** via CrispASR and ggml, CPU int8, off by default
  until its 504 MB GGUF is downloaded (SHA-256 checked); falls back to Hex's Whisper model
  when missing or unavailable. Added under `android/app/src/main/java/ly/anoma/hex/speech/`
  (`CrispEngine.kt`, `SpeechRouting.kt`, `Whisper.kt`, `ModelStore.kt`) and
  `android/app/src/main/cpp/crisp_bridge.c` (`libcrispbridge.so`).
- **Black & white palette**: Hex's neutral light/dark surfaces, black ink and actions in light mode, white ink and actions in dark mode; no colored accents.
- **Icon**: original Hex nested-hexagon mark (outer outline + inner filled hexagon) with a T cutout inside the inner hexagon, white on a flat black `#000000` background; adaptive icon with monochrome layer and 26% inset.
