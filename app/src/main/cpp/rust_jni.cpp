#include <jni.h>
#include <cstdint>

#if defined(EDUBRAIN_RUST_CORE_LINKED)
extern "C" {
uint32_t edubrain_core_abi_version();
uint8_t edubrain_core_priority_rank(uint8_t priority);
bool edubrain_core_timeout_is_valid(uint64_t timeout_ms);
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
