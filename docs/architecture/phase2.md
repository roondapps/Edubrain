# Phase 2 — Local AI inference

## Implemented in source

- `:app` builds the `arm64-v8a` JNI library with the Android NDK and CMake.
- CMake fetches the llama.cpp source at a fixed commit.
- Android CI downloads the Qwen3 1.7B Q4_K_M GGUF model from ggml-org on Hugging Face, verifies its fixed SHA-256 digest, and packages it as an uncompressed APK asset. The 1.28 GB model is not committed to Git.
- On first launch, ModelManager copies the bundled asset into app-private storage, verifies the GGUF header and SHA-256, and selects it as the default model.
- The model manager keeps checksum validation and app-private storage. The bundled model is installed automatically; users do not need to import a GGUF file.
- The native bridge provides model load/unload, streamed token callbacks and a
  cancellation flag. The Kotlin engine checks current available RAM before load.
- Conversation messages are stored in Room. Migration 1-to-2 preserves the
  existing projects table and adds the conversation table.
- The prompt context keeps recent messages under a character budget. Existing
  Create idea validation and persistence remain available.
- For Qwen3, this JNI path tokenizes a prepared prompt directly and does not
  expose llama.cpp chat-template keyword arguments such as `enable_thinking`.
  The prompt therefore uses Qwen3's `/no_think` user-message directive. A
  streaming parser independently suppresses `<think>` and analysis-channel
  content, and only a non-empty final answer is persisted in Room.

## Verification status

The source implementation is not equivalent to Phase 2 acceptance. This
environment has no Gradle executable/wrapper, Android SDK/NDK installation,
connected Android device, or packaged model artifact. Therefore Kotlin/Room compilation,
native CMake compilation, APK packaging, on-device Qwen3 1.7B Q4_K_M inference,
stream cancellation under load, and memory-pressure behavior are not verified.
Do not begin Phase 3 until those checks pass on a physical arm64 Android device.

## Required acceptance run

1. Build and run existing unit tests plus the GGUF integrity tests in CI.
2. Install the generated large APK on a physical Android 13 arm64 device with sufficient free storage.
3. Open Create and confirm the bundled Qwen3 model installs automatically and reports a valid checksum.
4. On the physical device, run: `Buatkan rencana pembelajaran tata surya untuk
   anak SD dalam lima bagian.` Confirm the UI shows only a final Indonesian
   answer, no `<think>` tag or internal reasoning, streaming remains visible,
   and the app does not crash.
5. Cancel a long response and confirm no cancelled or thinking-only answer is
   saved; confirm completed final-answer history remains after restarting.
6. Exercise low-memory refusal and unload/reload; record device, model digest,
   available RAM, APK artifact and observed results.
7. Only after 1–6 pass, consider Qwen3 4B Q4_K_M and then Phase 3.
