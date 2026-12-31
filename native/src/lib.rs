use jni::JNIEnv;
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jint, jstring};
use std::error::Error;
use tinyasr::{DEFAULT_BEAM, Models, Transcription};

fn transcribe(
    env: &mut JNIEnv,
    asr: &JString,
    vad: &JString,
    lang: &JString,
    pcm: &JFloatArray,
    threads: jint,
) -> Result<String, Box<dyn Error>> {
    let asr: String = env.get_string(asr)?.into();
    let vad: String = env.get_string(vad)?.into();
    let lang: String = env.get_string(lang)?.into();
    let mut audio = vec![0f32; env.get_array_length(pcm)? as usize];
    env.get_float_array_region(pcm, 0, &mut audio)?;

    let mut models = Models::load_file(asr, vad)?;
    models.set_threads(threads.max(1) as usize);
    let mut job = Transcription::new(&models, &lang, DEFAULT_BEAM)?;
    job.push(&audio);
    job.finish();

    let mut text = String::new();
    for word in job.flatten() {
        if !word.join && !text.is_empty() {
            text.push(' ');
        }
        text.push_str(&word.text);
    }
    Ok(text)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_marioleonardo_utilitymario_Asr_transcribe(
    mut env: JNIEnv,
    _: JClass,
    asr: JString,
    vad: JString,
    lang: JString,
    pcm: JFloatArray,
    threads: jint,
) -> jstring {
    let result = transcribe(&mut env, &asr, &vad, &lang, &pcm, threads)
        .and_then(|text| Ok(env.new_string(text)?.into_raw()));
    result.unwrap_or_else(|e| {
        let _ = env.throw_new("java/lang/IllegalStateException", e.to_string());
        std::ptr::null_mut()
    })
}
