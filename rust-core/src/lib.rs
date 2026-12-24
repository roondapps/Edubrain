//! Rust core for EDU BRAIN.
//!
//! Keep this crate independent from Android so its logic can be tested on CI.
//! Kotlin remains the Android/UI boundary; native integration is introduced
//! only after these contracts are covered by tests.

/// Stable priority ordering shared with the Android Dispatcher.
/// 0 = low, 1 = normal, 2 = high, 3 = critical.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(u8)]
pub enum TaskPriority {
    Low = 0,
    Normal = 1,
    High = 2,
    Critical = 3,
}

impl TryFrom<u8> for TaskPriority {
    type Error = ();

    fn try_from(value: u8) -> Result<Self, Self::Error> {
        match value {
            0 => Ok(Self::Low),
            1 => Ok(Self::Normal),
            2 => Ok(Self::High),
            3 => Ok(Self::Critical),
            _ => Err(()),
        }
    }
}

/// Returns the stable priority rank, or 0 for an unknown input.
pub fn priority_rank(priority: u8) -> u8 {
    TaskPriority::try_from(priority).map(|value| value as u8).unwrap_or(0)
}

/// A task timeout is valid only when it is positive.
pub fn timeout_is_valid(timeout_ms: u64) -> bool {
    timeout_ms > 0
}

/// C ABI kept intentionally small for the future Kotlin/JNI bridge.
#[no_mangle]
pub extern "C" fn edubrain_core_abi_version() -> u32 {
    1
}

#[no_mangle]
pub extern "C" fn edubrain_core_priority_rank(priority: u8) -> u8 {
    priority_rank(priority)
}

#[no_mangle]
pub extern "C" fn edubrain_core_timeout_is_valid(timeout_ms: u64) -> bool {
    timeout_is_valid(timeout_ms)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn priority_order_is_stable() {
        assert_eq!(priority_rank(0), 0);
        assert_eq!(priority_rank(1), 1);
        assert_eq!(priority_rank(2), 2);
        assert_eq!(priority_rank(3), 3);
    }

    #[test]
    fn unknown_priority_is_safe() {
        assert_eq!(priority_rank(255), 0);
    }

    #[test]
    fn timeout_must_be_positive() {
        assert!(!timeout_is_valid(0));
        assert!(timeout_is_valid(1));
        assert!(timeout_is_valid(120_000));
    }

    #[test]
    fn c_abi_is_callable() {
        assert_eq!(edubrain_core_abi_version(), 1);
        assert_eq!(edubrain_core_priority_rank(3), 3);
        assert!(!edubrain_core_timeout_is_valid(0));
    }
}
