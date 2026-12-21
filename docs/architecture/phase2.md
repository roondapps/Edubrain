# Phase 2 — Local AI inference

## Implemented in source

- `:app` builds the `arm64-v8a` JNI library with the Android NDK and CMake.
- CMake fetches the llama.cpp source at a fixed commit; no model weights are part
  of the repository or APK.
- Create uses the Android document picker for user-initiated `.gguf` import into
  app-private storage. It checks the GGUF magic header and writes a SHA-256
  sidecar; integrity is checked again before loading.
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
connected Android device, or model weights. Therefore Kotlin/Room compilation,
native CMake compilation, APK packaging, on-device Qwen3 1.7B Q4_K_M inference,
stream cancellation under load, and memory-pressure behavior are not verified.
Do not begin Phase 3 until those checks pass on a physical arm64 Android device.

## Required acceptance run

1. Build and run existing unit tests plus the GGUF integrity tests in CI.
2. Install the generated APK on a physical Android 13 arm64 device.
3. Import a user-provided Qwen3 1.7B Q4_K_M GGUF and verify checksum state.
4. On the physical device, run: `Buatkan rencana pembelajaran tata surya untuk
   anak SD dalam lima bagian.` Confirm the UI shows only a final Indonesian
   answer, no `<think>` tag or internal reasoning, streaming remains visible,
   and the app does not crash.
5. Cancel a long response and confirm no cancelled or thinking-only answer is
   saved; confirm completed final-answer history remains after restarting.
6. Exercise low-memory refusal and unload/reload; record device, model digest,
   available RAM, APK artifact and observed results.
7. Only after 1–6 pass, consider Qwen3 4B Q4_K_M and then Phase 3.
