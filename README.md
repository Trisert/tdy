# Tdy

**Tdy** is an offline Android keyboard (IME) with on-device dictation. It is a fork of
[Hex](https://github.com/anomalyco/hex) by Anomaly (MIT License, Copyright (c) 2026
Christopher Langton): Tdy keeps Hex's Android keyboard, languages, UI and on-device
Whisper/Parakeet engines, renames the app to Tdy, applies a minimal Hex-style neutral theme with Harbor dawn
night ink and a minimal white slanted-T + crescent-swoosh icon on flat `#0F1A30` (designed with Jev decisions), and adds Italian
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
- **Minimal palette**: Hex-like neutral light/dark surfaces, Harbor dawn night ink
  `#0F1A30`, restrained rose accent text (`#8C5D60` / `#D9AB9E`) and neutral slate keys.
- **T + swoosh icon**: white two-stroke T monogram: curved tapered crossbar swoosh + slanted tapered stem (SpaceX-inspired, no separate slash) on a flat
  `#0F1A30` background; bounding box 52 × 46 in the 108 viewport, exactly centred on (54,54); adaptive
  launcher icon with monochrome layer, quick tile, strip and voice bar. Design chosen via Jev decision model.
- App name, setup strings, diagnostics, notifications, signature default, exported words
  metadata and docs rebranded to **Tdy**.

Internal identifiers keep Hex's namespace (`ly.anoma.hex`, `HexKeyboard`, `HexSettings`,
`HexTheme`, `hex-words` file format/MIME) so upstream fixes remain easy to merge. These are
not user-facing. Hex is cited in the privacy screen, `credits.txt`, `LICENSE`,
`THIRD_PARTY_NOTICES.md` and `README.hex.md`.

## Build (Android)

```sh
cd android
export JAVA_HOME=/home/nicola/.local/share/jdk/jdk-21.0.13.1+2
export PATH=$JAVA_HOME/bin:$PATH
./gradlew assembleDebug --console=plain
./gradlew testDebugUnitTest --console=plain
```

The debug APK is at `android/app/build/outputs/apk/debug/app-debug.apk` (applicationId
`dev.tdy`, label Tdy). The Cohere GGUF is not bundled: the app downloads it on demand or it
can be placed in the app's private `no_backup/` directory with its SHA-256 name.

## Models

- Cohere Transcribe 2.0 Nano Q8_0: 504,498,240 bytes, SHA-256
  `190d17c4cc5eb57cea55d4b8dae41ec1c033c6f7e8a7bd1efcd526d0cc4e9037`,
  from `cstr/cohere-transcribe-2.0-nano-GGUF` at revision
  `e6ea048e799a67d0d41085ccb48d72f34a6aaecb`.
- Prebuilt arm64 engine (`cohere-nano-engine-arm64-fast.zip`, SHA-256
  `d64e82c6e18a36b91f3a89c8fd98f3d74c2238e4ca712c5c158a0ef875defbbf`) in
  `android/app/src/main/assets/engine/fast/`.

## Credits

Tdy is built on **Hex** by Anomaly — thank you to Christopher Langton and the Hex
contributors. Hex's MIT license and copyright notice are retained in `LICENSE`; the
upstream README and Android specification are retained in `README.hex.md` and
`android/README.hex.md`.
