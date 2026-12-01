use core::f64::consts::TAU;

pub const SAMPLE_RATE: u32 = 22_050;
const LOOP_SECONDS: u32 = 3;
pub const LOOP_FRAMES: usize = (SAMPLE_RATE * LOOP_SECONDS) as usize;

pub enum Tone {
    Water,
    Dust,
}

impl Tone {
    pub fn pcm_samples(&self) -> impl Iterator<Item = i16> + '_ {
        (0..LOOP_FRAMES).map(|frame| {
            let time = frame as f64 / f64::from(SAMPLE_RATE);
            let sample = self.sample(time) * 0.8 * f64::from(i16::MAX);
            // Rounds to the nearest integer while keeping the pure Rust core allocator-free.
            (sample + 0.5_f64.copysign(sample)) as i16
        })
    }

    fn sample(&self, time: f64) -> f64 {
        match self {
            Self::Water => {
                let pulse = 0.55 + 0.45 * cosine(TAU * 2.0 * time);
                sine(TAU * 165.0 * time) * pulse
            }
            Self::Dust => {
                let sweep = TAU * time / f64::from(LOOP_SECONDS);
                // Integrate a sinusoidal frequency sweep from 280 to 720 Hz.
                let phase = TAU * 500.0 * time + 220.0 * f64::from(LOOP_SECONDS) * sine(sweep);
                sine(phase)
            }
        }
    }
}

#[cfg(target_os = "android")]
#[link(name = "m")]
extern "C" {
    fn sin(value: f64) -> f64;
    fn cos(value: f64) -> f64;
}

fn sine(value: f64) -> f64 {
    #[cfg(target_os = "android")]
    // Android's libm supplies trigonometry without requiring Rust's standard library.
    unsafe {
        sin(value)
    }
    #[cfg(not(target_os = "android"))]
    value.sin()
}

fn cosine(value: f64) -> f64 {
    #[cfg(target_os = "android")]
    // Android's libm supplies trigonometry without requiring Rust's standard library.
    unsafe {
        cos(value)
    }
    #[cfg(not(target_os = "android"))]
    value.cos()
}
