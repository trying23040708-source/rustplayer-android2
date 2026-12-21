use std::ffi::c_void;

/// Next queue index, or -1 to stop. repeat: 0 off, 1 all, 2 one.
pub fn next_index(cur: i32, len: i32, forward: bool, shuffle: bool, repeat: i32, auto: bool, seed: i32) -> i32 {
    if len <= 0 { return -1; }
    if auto && repeat == 2 { return cur; }
    if shuffle && len > 1 { return (cur + 1 + seed.rem_euclid(len - 1)) % len; }
    if !forward { return (cur - 1).rem_euclid(len); }
    if cur + 1 < len { cur + 1 } else if !auto || repeat == 1 { 0 } else { -1 }
}

#[no_mangle]
pub extern "system" fn Java_app_rustplayer_Core_next(_env: *mut c_void, _this: *mut c_void, cur: i32, len: i32,
    forward: u8, shuffle: u8, repeat: i32, auto: u8, seed: i32) -> i32 {
    next_index(cur, len, forward != 0, shuffle != 0, repeat, auto != 0, seed)
}

#[cfg(test)]
mod tests {
    use super::next_index as n;
    #[test]
    fn queue_rules() {
        assert_eq!(n(2, 3, true, false, 0, true, 0), -1);
        assert_eq!(n(2, 3, true, false, 1, true, 0), 0);
        assert_eq!(n(1, 3, true, false, 2, true, 0), 1);
        assert_eq!(n(0, 3, false, false, 0, false, 0), 2);
        for s in -9..9 { assert_ne!(n(1, 3, true, true, 0, false, s), 1); }
    }
}
