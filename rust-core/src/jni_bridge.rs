use crate::dsp::{analyze_frame, generate_wave, MAX_FRAME};
use jni::{
    objects::{JFloatArray, JObject},
    sys::{jdouble, jfloat, jfloatArray, jint},
    JNIEnv,
};
use std::panic::{catch_unwind, AssertUnwindSafe};

#[no_mangle]
pub extern "system" fn Java_local_signallab_nativebridge_SignalLabNative_analyzeFrame(
    env: JNIEnv,
    _this: JObject,
    input: JFloatArray,
    rate: jint,
) -> jfloatArray {
    catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<_> {
        let len = if input.is_null() {
            0
        } else {
            env.get_array_length(&input)? as usize
        };
        let count = len.min(MAX_FRAME);
        let mut samples = vec![0.; count];
        if count > 0 {
            env.get_float_array_region(&input, (len - count) as jint, &mut samples)?;
        }
        let frame = catch_unwind(|| analyze_frame(&samples, rate.max(0) as u32))
            .unwrap_or_else(|_| analyze_frame(&[], 0));
        let output = env.new_float_array(frame.len() as jint)?;
        env.set_float_array_region(&output, 0, &frame)?;
        Ok(output.into_raw())
    }))
    .ok()
    .and_then(Result::ok)
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_local_signallab_nativebridge_SignalLabNative_generateWave(
    env: JNIEnv,
    _this: JObject,
    waveform: jint,
    freq: jfloat,
    amplitude: jfloat,
    rate: jint,
    phase_in: jdouble,
    output: JFloatArray,
) -> jdouble {
    let initial = if (0.0..1.0).contains(&phase_in) {
        phase_in
    } else {
        0.
    };
    catch_unwind(AssertUnwindSafe(|| -> jni::errors::Result<_> {
        if output.is_null() {
            return Ok(initial);
        }
        let mut phase = initial;
        let len = env.get_array_length(&output)? as usize;
        let mut chunk = [0.; 1024];
        for start in (0..len).step_by(chunk.len()) {
            let count = (len - start).min(chunk.len());
            phase = generate_wave(
                waveform,
                freq,
                amplitude,
                rate.max(0) as u32,
                phase,
                &mut chunk[..count],
            );
            env.set_float_array_region(&output, start as jint, &chunk[..count])?;
        }
        Ok(phase)
    }))
    .ok()
    .and_then(Result::ok)
    .unwrap_or(initial)
}
