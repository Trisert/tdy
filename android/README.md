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
- **Black & white palette** (Hex's neutral light/dark surfaces): white/grey pages and keys, black ink and actions in light mode, near-black pages with white ink/actions in dark mode; no colored accents (Harbor key theme removed).
- **Icon**: original Hex nested-hexagon mark (outer outline + inner filled hexagon) with a
  T cutout inside the inner hexagon, white on a flat black `#000000` background
  (`tdy_launcher_foreground.xml`, `tdy_launcher_mono.xml`, `ic_launcher_background.xml`);
  `tdy_mark.xml`/`tdy_mark_mono.xml` use the same mark in the header, quick tile, strip
  and voice bar. Adaptive icon uses Hex's original 26% inset.
- **Cohere Transcribe 2.0 Nano** (Italian) via CrispASR/ggml:
  - `src/main/cpp/crisp_bridge.c` → `libcrispbridge.so` (JNI; `dlopen`s the prebuilt
    engine from app-private storage; `check-imports.cmake` allows `dlopen` only for it)
  - `src/main/assets/engine/fast/*.so.pack` (6 arm64 libraries stored compressed as `.pack`
    and extracted to app-private `speech/crisp/fast/*.so` on update: `libomp`,
    `libggml-base`, `libggml-cpu`, `libggml-vulkan`, `libggml`, `libcrispasr`)
  - `speech/CrispEngine.kt`, `speech/ModelStore.kt` (`ModelStore.cohere`),
    `speech/SpeechRouting.kt` (`Engine.Cohere`), `speech/Whisper.kt` (`openCohere`,
    `decodeCohere`) and Settings › Dictation's Cohere model row (with live progress bar).
  - **Vulkan GPU (Labs › Dictation › Vulkan GPU, experimental, off by default)**: shown
    only where `CrispEngine.vulkanSupported()` matches the measured Exynos 2400 /
    Xclipse 940 (`s5e9945`/`erd9945`) and the fast CPU features. The bridge sets
    `KSTEP=4`, `GQA_BROADCAST=1`, `DIRECT_CONV=1` and `GGML_VK_PIPELINE_CACHE` before opening
    the Vulkan session; the pipeline cache (`files/speech/crisp/vk-pipe-<versionCode>.bin`,
    ~165 KB) is saved after the first successful Vulkan transcription and on close, making
    the next process start skip the ~2.5 s pipeline compile. Any GPU open failure falls back
    to the CPU session transparently; the default stays CPU. Patch source:
    `../docs/vulkan-pipeline-cache.patch`.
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
