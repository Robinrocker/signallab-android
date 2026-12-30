use rustfft::{num_complex::Complex32, FftPlanner};
use std::cell::RefCell;

pub const BINS: usize = 256;
pub type Frame = [f32; 7 + BINS];
// Bound live audio memory even for oversized JNI arrays. Analyze the latest window.
pub const MAX_FRAME: usize = 65536;
thread_local! {
    static PLANNER: RefCell<FftPlanner<f32>> = RefCell::new(FftPlanner::new());
}

fn db(x: f32) -> f32 {
    (20.0 * x.log10()).clamp(-120., 0.)
}

fn vertex(a: f32, b: f32, c: f32) -> f32 {
    let curvature = a - 2. * b + c;
    if curvature < 0. {
        (0.5 * (a - c) / curvature).clamp(-0.5, 0.5)
    } else {
        0.
    }
}

// First strong local maximum of normalized autocorrelation. Require two periods.
// Thin the sum, keeping the delay grid at the original sample rate.
fn pitch(x: &[f32], rate: f32) -> f32 {
    let first = ((rate / 2000.).floor() as usize).max(2);
    let last = ((rate / 50.).ceil() as usize).min(x.len() / 2);
    if first > last {
        return 0.;
    }
    let stride = (rate as usize / 16000).max(1);
    let correlation = |lag: usize| {
        let (mut xy, mut power) = (0., 0.);
        for i in (0..x.len() - lag).step_by(stride) {
            let (a, b) = (x[i], x[i + lag]);
            xy += a * b;
            power += a * a + b * b;
        }
        2. * xy / power.max(1e-20)
    };
    let mut left = correlation(first - 1);
    let mut mid = correlation(first);
    let mut best = (0., 0.);
    for lag in first..=last {
        let right = correlation(lag + 1);
        if mid >= 0.8 && mid > left && mid >= right {
            let hz = rate / (lag as f32 + vertex(left, mid, right));
            if (49.95..=2002.).contains(&hz) && mid > best.0 + 0.03 {
                best = (mid, hz.clamp(50., 2000.));
                if mid > 0.99 {
                    break;
                }
            }
        }
        left = mid;
        mid = right;
    }
    best.1
}

/// Contract order: RMS, estimated SPL, spectral peak, pitch, MIDI, cents, count, bins.
pub fn analyze_frame(samples: &[f32], sample_rate: u32) -> Frame {
    let samples = &samples[samples.len().saturating_sub(MAX_FRAME)..];
    let n = samples.len();
    let mut result = [-120.; 7 + BINS];
    result[..7].copy_from_slice(&[-120., 0., 0., 0., -1., 0., BINS as f32]);
    if n == 0 {
        return result;
    }
    let mut x: Vec<_> = samples
        .iter()
        .map(|&s| if s.is_finite() { s.clamp(-1., 1.) } else { 0. })
        .collect();
    result[0] = db((x.iter().map(|&v| f64::from(v).powi(2)).sum::<f64>() / n as f64).sqrt() as f32);
    result[1] = (result[0] + 94.).max(0.);
    if n < 4 || sample_rate <= 40 || result[0] <= -120. {
        return result;
    }
    let rate = sample_rate as f32;
    let mean = (x.iter().map(|&v| v as f64).sum::<f64>() / n as f64) as f32;
    let len = (2 * n).next_power_of_two().max(512);
    let mut spectrum = vec![Complex32::default(); len];
    for (i, v) in x.iter_mut().enumerate() {
        *v -= mean;
        let window = 0.5 - 0.5 * (std::f32::consts::TAU * i as f32 / n as f32).cos();
        spectrum[i].re = *v * window;
    }
    PLANNER
        .with(|p| p.borrow_mut().plan_fft_forward(len))
        .process(&mut spectrum);
    let mag: Vec<_> = spectrum[..=len / 2]
        .iter()
        .map(|v| v.norm() * 4. / n as f32)
        .collect();
    let step = rate / len as f32;
    let nyquist = len / 2;
    let start = ((20. / step).round() as usize).clamp(1, nyquist);
    let k = (start..=nyquist)
        .max_by(|&a, &b| mag[a].total_cmp(&mag[b]))
        .unwrap_or(start);
    if mag[k] < 1e-6 {
        return result;
    }
    let offset = if k < nyquist {
        vertex(
            mag[k - 1].max(1e-12).ln(),
            mag[k].ln(),
            mag[k + 1].max(1e-12).ln(),
        )
    } else {
        0.
    };
    result[2] = (k as f32 + offset) * step;
    // Peak pooling preserves narrow tones. Interpolate sub-bin bands.
    let edge =
        |i: usize| (20. * (rate / 40.).powf(i as f32 / BINS as f32) / step).min(nyquist as f32);
    let mut lo = edge(0);
    for (i, bin) in result[7..].iter_mut().enumerate() {
        let hi = edge(i + 1);
        let interpolate = |pos: f32| {
            let j = pos as usize;
            mag[j] + (pos - j as f32) * (mag[(j + 1).min(nyquist)] - mag[j])
        };
        let mut level = interpolate(lo).max(interpolate(hi));
        for &value in &mag[lo.ceil() as usize..hi.floor() as usize + 1] {
            level = level.max(value);
        }
        *bin = db(level);
        lo = hi;
    }
    if n >= 32 {
        let hz = pitch(&x, rate);
        if hz > 0. {
            let midi = 69. + 12. * (hz / 440.).log2();
            result[3..6].copy_from_slice(&[hz, midi, (midi - midi.round()) * 100.]);
        }
    }
    result
}

// Counter-based noise: phase transports the exact 32-bit sample index across calls.
fn white(mut i: u32) -> f32 {
    i = i.wrapping_add(0x9e3779b9);
    i = (i ^ (i >> 16)).wrapping_mul(0x7feb352d);
    i = (i ^ (i >> 15)).wrapping_mul(0x846ca68b);
    (i ^ (i >> 16)) as f32 / 2147483648. - 1.
}

pub fn generate_wave(
    waveform: i32,
    freq_hz: f32,
    amplitude: f32,
    sample_rate: u32,
    phase_in: f64,
    out_buf: &mut [f32],
) -> f64 {
    let mut phase = if (0.0..1.0).contains(&phase_in) {
        phase_in
    } else {
        0.
    };
    if sample_rate == 0
        || !amplitude.is_finite()
        || !freq_hz.is_finite()
        || !(0..=5).contains(&waveform)
    {
        out_buf.fill(0.);
        return phase;
    }
    let gain = amplitude.clamp(0., 1.);
    let step = freq_hz.clamp(20., 20000.) as f64 / sample_rate as f64;
    const SCALE: f64 = 4294967296.;
    let mut index = (phase * SCALE) as u32;
    for out in out_buf {
        let value = match waveform {
            0 => (phase * std::f64::consts::TAU).sin() as f32,
            1 => {
                if phase < 0.5 {
                    1.
                } else {
                    -1.
                }
            }
            2 => 1. - 4. * (phase as f32 - 0.5).abs(),
            3 => 2. * phase as f32 - 1.,
            4 => white(index),
            // Voss-style independent octaves, with a fresh white component.
            _ => {
                (0..12)
                    .map(|oct| white((index >> oct) ^ (oct * 0x10000000)))
                    .sum::<f32>()
                    / 12.
            }
        };
        *out = value.clamp(-1., 1.) * gain;
        if waveform >= 4 {
            index = index.wrapping_add(1);
            phase = index as f64 / SCALE;
        } else {
            phase = (phase + step).fract();
        }
    }
    phase
}

#[cfg(test)]
mod tests {
    use super::*;
    fn tone(hz: f32, n: usize, rate: u32) -> Vec<f32> {
        (0..n)
            .map(|i| (std::f32::consts::TAU * hz * i as f32 / rate as f32).sin())
            .collect()
    }

    #[test]
    fn peak_and_pitch() {
        for rate in [44100, 48000] {
            for n in [2048, 4096, 4093] {
                for hz in [440., 1000.] {
                    let a = analyze_frame(&tone(hz, n, rate), rate);
                    assert!((a[2] - hz).abs() < 3., "{hz}: {}", a[2]);
                    assert!((a[3] - hz).abs() < 1., "{hz}: {}", a[3]);
                    assert_eq!(a[6], 256.);
                    assert_eq!(a.len(), 263);
                    let bin = ((hz / 20.).ln() / (rate as f32 / 40.).ln() * 256.) as usize;
                    assert!(a[7 + bin] > -1.);
                }
            }
        }
    }

    #[test]
    fn a4_and_detuning() {
        for cents in [-31., 0., 26.] {
            let hz = 440. * 2f32.powf(cents / 1200.);
            let a = analyze_frame(&tone(hz, 4096, 48000), 48000);
            assert!((a[4] - 69. - cents / 100.).abs() < 0.01);
            assert!((a[5] - cents).abs() < 1.);
        }
    }

    #[test]
    fn pitch_limits_and_harmonics() {
        for hz in [50., 82.41, 2000.] {
            let a = analyze_frame(&tone(hz, 4096, 48000), 48000);
            assert!((a[3] - hz).abs() < 1., "{hz}: {}", a[3]);
        }
        let x: Vec<_> = tone(220., 4096, 48000)
            .iter()
            .zip(tone(440., 4096, 48000))
            .map(|(a, b)| 0.3 * a + 0.65 * b)
            .collect();
        let a = analyze_frame(&x, 48000);
        assert!((a[2] - 440.).abs() < 3. && (a[3] - 220.).abs() < 1.);
    }

    #[test]
    fn levels_and_silence() {
        let a = analyze_frame(&[0.; 4096], 48000);
        assert_eq!(a[..7], [-120., 0., 0., 0., -1., 0., 256.]);
        assert!(a[7..].iter().all(|&v| v == -120.));
        let a = analyze_frame(&tone(750., 4096, 48000), 48000);
        assert!((a[0] + 3.0103).abs() < 0.001);
        assert!((a[1] - 90.9897).abs() < 0.001);
        let a = analyze_frame(&[0.5; 4096], 48000);
        assert!((a[0] + 6.0206).abs() < 0.001);
        assert_eq!(a[2], 0.);
    }

    #[test]
    fn arbitrary_lengths_and_bad_input() {
        for n in [0, 1, 2, 3, 4, 31, 32, 99, 255, 256, 777, MAX_FRAME + 1] {
            let mut x = tone(440., n, 48000);
            if n > 0 {
                x[0] = f32::NAN;
            }
            for rate in [0, 41, 48000, u32::MAX] {
                let a = analyze_frame(&x, rate);
                assert!(a.iter().all(|v| v.is_finite()));
                assert!(a[7..].iter().all(|v| (-120. ..=0.).contains(v)));
            }
        }
    }

    #[test]
    fn all_waves_continue_across_chunks() {
        for w in 0..6 {
            let mut full = [0.; 4096];
            let mut split = [0.; 4096];
            let run = |p, b: &mut [f32]| generate_wave(w, 443., 0.7, 48000, p, b);
            let end = run(0.17, &mut full);
            let mut phase = 0.17;
            for chunk in split.chunks_mut(373) {
                phase = run(phase, chunk);
            }
            assert_eq!(full, split);
            assert_eq!(end, phase);
            assert!((0.0..1.0).contains(&phase));
            assert!(full.iter().all(|v| v.abs() <= 0.7));
            assert!(full.iter().any(|v| v.abs() > 0.1));
            if w >= 4 {
                assert_eq!(analyze_frame(&full, 48000)[4], -1.);
            }
        }
    }

    #[test]
    fn periodic_shapes_and_invalid_gain() {
        for (w, expected) in [
            [0., 1., 0., -1.],
            [1., 1., -1., -1.],
            [-1., 0., 1., 0.],
            [-1., -0.5, 0., 0.5],
        ]
        .iter()
        .enumerate()
        {
            let mut buf = [0.; 4];
            assert_eq!(generate_wave(w as i32, 12000., 2., 48000, 0., &mut buf), 0.);
            for (a, b) in buf.iter().zip(expected) {
                assert!((a - b).abs() < 1e-6);
            }
            generate_wave(w as i32, 440., f32::NAN, 0, f64::NAN, &mut buf);
            assert_eq!(buf, [0.; 4]);
        }
    }
}
