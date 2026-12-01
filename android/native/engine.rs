#![no_std]

use core::panic::PanicInfo;

#[path = "../../src/tone.rs"]
mod tone;

extern "C" {
    fn abort() -> !;
}

#[panic_handler]
fn panic(_info: &PanicInfo) -> ! {
    // A panic must terminate the process rather than unwind into JNI.
    unsafe { abort() }
}

#[no_mangle]
pub extern "C" fn resonate_sample_rate() -> u32 {
    tone::SAMPLE_RATE
}

#[no_mangle]
pub extern "C" fn resonate_loop_frames() -> usize {
    tone::LOOP_FRAMES
}

/// Writes a mono PCM loop into a valid, aligned output buffer of at least `frames` samples.
#[no_mangle]
pub unsafe extern "C" fn resonate_render(mode: u32, output: *mut i16, frames: usize) -> bool {
    let preset = match mode {
        0 => tone::Tone::Water,
        1 => tone::Tone::Dust,
        _ => return false,
    };
    if output.is_null() || frames < tone::LOOP_FRAMES {
        return false;
    }

    // The JNI bridge owns this buffer and supplies its frame count.
    let output = unsafe { core::slice::from_raw_parts_mut(output, tone::LOOP_FRAMES) };
    for (destination, sample) in output.iter_mut().zip(preset.pcm_samples()) {
        *destination = sample;
    }
    true
}
