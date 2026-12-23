# Phase 3 — Dispatcher

## Implementation source and tests added

- An application-scoped `DispatcherContainer` is intended to share the Room database, GGUF
  manager, llama.cpp engine, and a mutex-protected model router between Create
  and Dispatcher. The router selects only integrity-checked local models and
  rejects a load when the current available RAM is below a conservative
  model-size estimate.
- `IndonesianIntentEngine` classifies common Indonesian requests into question,
  research, writing, analysis, coding, planning, creative, education, and
  project-management categories. Explicit English-language requests are
  preserved; Indonesian is the default.
- `StructuredTaskPlanner` turns ordered lists and explicit sequential phrases
  into subtasks. `PriorityTaskQueue` retains priority/FIFO order and releases
  dependent tasks only after prerequisites are complete.
- `DispatcherExecutionEngine` streams per-task progress with `Flow`, runs
  subtasks in dependency order, applies inference timeouts and one bounded
  retry, supports cancellation, validates final output, and records task and
  subtask lifecycle/results.
- Room schema version 3 adds task history and typed memory tables through a
  non-destructive 2-to-3 migration. Dispatcher saves only final validated
  answers to conversation history; the llama.cpp/Qwen3 output parser remains
  responsible for suppressing internal thinking channels.
- Create has Dispatcher submission/progress/cancellation wiring in addition to
  the existing idea-save and direct-chat capabilities. The Projects screen
  history integration has not been verified to compile.

## Verification and limitations

Unit and fake-backed integration tests have been added for classification, task planning,
priority/FIFO/dependencies, result validation, model integrity routing,
streaming, timeout, cancellation, execution status, and final Room DAO writes.
They have not yet been run. These tests do not establish native inference correctness, Android lifecycle
behavior, migration behavior on an upgraded device, or physical-device memory
limits.

The Phase 2 physical checks for the updated Qwen3 parser and the complete Phase
3 acceptance run remain required on an arm64 Android device. CI must compile
Kotlin/Room, build the native arm64 library and debug APK, and publish the
test/APK artifacts before this implementation can be treated as accepted.
