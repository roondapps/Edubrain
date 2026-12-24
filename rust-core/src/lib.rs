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

/// Selects the next dependency-ready task from parallel arrays.
/// Highest priority wins; equal priorities use the smallest insertion sequence.
/// Returns -1 when no task is ready or the input pointers are invalid.
#[no_mangle]
pub unsafe extern "C" fn edubrain_core_select_next_ready(
    priorities: *const u8,
    sequences: *const u64,
    ready: *const u8,
    len: usize,
) -> i32 {
    if len == 0 || priorities.is_null() || sequences.is_null() || ready.is_null() {
        return -1;
    }

    let priorities = std::slice::from_raw_parts(priorities, len);
    let sequences = std::slice::from_raw_parts(sequences, len);
    let ready = std::slice::from_raw_parts(ready, len);
    let mut selected: Option<usize> = None;

    for index in 0..len {
        if ready[index] == 0 {
            continue;
        }
        selected = match selected {
            None => Some(index),
            Some(current)
                if priorities[index] > priorities[current]
                    || (priorities[index] == priorities[current]
                        && sequences[index] < sequences[current]) => Some(index),
            current => current,
        };
    }

    selected.and_then(|index| i32::try_from(index).ok()).unwrap_or(-1)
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
    fn ready_selection_prefers_priority_then_fifo() {
        let priorities = [1, 3, 3, 2];
        let sequences = [0, 9, 4, 1];
        let ready = [1, 1, 1, 1];
        let selected = unsafe {
            edubrain_core_select_next_ready(
                priorities.as_ptr(), sequences.as_ptr(), ready.as_ptr(), priorities.len(),
            )
        };
        assert_eq!(selected, 2);
    }

    #[test]
    fn ready_selection_skips_blocked_tasks() {
        let priorities = [3, 2, 1];
        let sequences = [0, 1, 2];
        let ready = [0, 1, 1];
        let selected = unsafe {
            edubrain_core_select_next_ready(
                priorities.as_ptr(), sequences.as_ptr(), ready.as_ptr(), priorities.len(),
            )
        };
        assert_eq!(selected, 1);
    }

    #[test]
    fn ready_selection_returns_minus_one_when_nothing_is_ready() {
        let priorities = [3, 2];
        let sequences = [0, 1];
        let ready = [0, 0];
        let selected = unsafe {
            edubrain_core_select_next_ready(
                priorities.as_ptr(), sequences.as_ptr(), ready.as_ptr(), priorities.len(),
            )
        };
        assert_eq!(selected, -1);
    }

    #[test]
    fn c_abi_is_callable() {
        assert_eq!(edubrain_core_abi_version(), 1);
        assert_eq!(edubrain_core_priority_rank(3), 3);
        assert!(!edubrain_core_timeout_is_valid(0));
    }
}
