#include <jni.h>
#include <cstdint>
#include <vector>

#if defined(EDUBRAIN_RUST_CORE_LINKED)
extern "C" {
uint32_t edubrain_core_abi_version();
uint8_t edubrain_core_priority_rank(uint8_t priority);
bool edubrain_core_timeout_is_valid(uint64_t timeout_ms);
int32_t edubrain_core_select_next_ready(
    const uint8_t* priorities,
    const uint64_t* sequences,
    const uint8_t* ready,
    size_t len);
}
#else
// Safe compatibility fallback for developers building without Rust installed.
extern "C" uint32_t edubrain_core_abi_version() { return 0; }
extern "C" uint8_t edubrain_core_priority_rank(uint8_t priority) {
    return priority <= 3 ? priority : 0;
}
extern "C" bool edubrain_core_timeout_is_valid(uint64_t timeout_ms) {
    return timeout_ms > 0;
}
extern "C" int32_t edubrain_core_select_next_ready(
    const uint8_t* priorities,
    const uint64_t* sequences,
    const uint8_t* ready,
    size_t len) {
    int32_t selected = -1;
    for (size_t i = 0; i < len; ++i) {
        if (ready[i] == 0) continue;
        if (selected < 0 ||
            priorities[i] > priorities[selected] ||
            (priorities[i] == priorities[selected] &&
             sequences[i] < sequences[selected])) {
            selected = static_cast<int32_t>(i);
        }
    }
    return selected;
}
#endif

extern "C" JNIEXPORT jint JNICALL
Java_com_edubrain_mobile_braincore_dispatcher_RustDispatcherCoreNative_abiVersion(
    JNIEnv *, jobject) {
    return static_cast<jint>(edubrain_core_abi_version());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_edubrain_mobile_braincore_dispatcher_RustDispatcherCoreNative_priorityRank(
    JNIEnv *, jobject, jint priority) {
    if (priority < 0 || priority > 3) return 0;
    return static_cast<jint>(edubrain_core_priority_rank(static_cast<uint8_t>(priority)));
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_edubrain_mobile_braincore_dispatcher_RustDispatcherCoreNative_timeoutIsValid(
    JNIEnv *, jobject, jlong timeoutMillis) {
    if (timeoutMillis <= 0) return JNI_FALSE;
    return edubrain_core_timeout_is_valid(static_cast<uint64_t>(timeoutMillis))
        ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_edubrain_mobile_braincore_dispatcher_RustDispatcherCoreNative_selectNextReady(
    JNIEnv *env, jobject, jintArray priorityArray, jlongArray sequenceArray,
    jbooleanArray readyArray) {
    if (priorityArray == nullptr || sequenceArray == nullptr || readyArray == nullptr) {
        return -1;
    }

    const jsize count = env->GetArrayLength(priorityArray);
    if (env->GetArrayLength(sequenceArray) != count ||
        env->GetArrayLength(readyArray) != count || count == 0) {
        return -1;
    }

    std::vector<jint> rawPriorities(static_cast<size_t>(count));
    std::vector<jlong> rawSequences(static_cast<size_t>(count));
    std::vector<jboolean> rawReady(static_cast<size_t>(count));
    env->GetIntArrayRegion(priorityArray, 0, count, rawPriorities.data());
    env->GetLongArrayRegion(sequenceArray, 0, count, rawSequences.data());
    env->GetBooleanArrayRegion(readyArray, 0, count, rawReady.data());
    if (env->ExceptionCheck()) return -1;

    std::vector<uint8_t> priorities(static_cast<size_t>(count));
    std::vector<uint64_t> sequences(static_cast<size_t>(count));
    std::vector<uint8_t> ready(static_cast<size_t>(count));
    for (jsize i = 0; i < count; ++i) {
        priorities[static_cast<size_t>(i)] =
            rawPriorities[static_cast<size_t>(i)] < 0 ||
            rawPriorities[static_cast<size_t>(i)] > 3
                ? 0 : static_cast<uint8_t>(rawPriorities[static_cast<size_t>(i)]);
        sequences[static_cast<size_t>(i)] =
            static_cast<uint64_t>(rawSequences[static_cast<size_t>(i)]);
        ready[static_cast<size_t>(i)] =
            rawReady[static_cast<size_t>(i)] == JNI_TRUE ? 1 : 0;
    }

    return static_cast<jint>(edubrain_core_select_next_ready(
        priorities.data(), sequences.data(), ready.data(), priorities.size()));
}
