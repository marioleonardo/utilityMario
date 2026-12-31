use jni::JNIEnv;
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jint, jlong, jstring};
use std::error::Error;
use std::sync::mpsc::{Receiver, SyncSender, sync_channel};
use std::thread::{JoinHandle, spawn};
use tinyasr::{DEFAULT_BEAM, Models, Transcription};

type Fallible<T> = Result<T, Box<dyn Error>>;

/// Il thread carica il modello e trascrive mentre l'audio arriva; alla fine libera tutto.
struct Job {
    audio: SyncSender<Vec<f32>>,
    text: JoinHandle<Result<String, String>>,
}

fn run(asr: &str, vad: &str, lang: &str, threads: usize, audio: Receiver<Vec<f32>>) -> Result<String, String> {
    let mut models = Models::load_file(asr, vad)?;
    models.set_threads(threads);
    let mut job = Transcription::new(&models, lang, DEFAULT_BEAM)?;
    let mut text = String::new();
    let mut drain = |job: &mut Transcription| {
        for word in job.flatten() {
            if !word.join && !text.is_empty() {
                text.push(' ');
            }
            text.push_str(&word.text);
        }
    };
    for chunk in audio {
        job.push(&chunk);
        drain(&mut job);
    }
    job.finish();
    drain(&mut job);
    Ok(text)
}

fn throw<T: Default>(env: &mut JNIEnv, result: Fallible<T>) -> T {
    result.unwrap_or_else(|e| {
        let _ = env.throw_new("java/lang/IllegalStateException", e.to_string());
        T::default()
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_marioleonardo_utilitymario_Asr_start(
    mut env: JNIEnv,
    _: JClass,
    asr: JString,
    vad: JString,
    lang: JString,
    threads: jint,
) -> jlong {
    let result = (|| -> Fallible<jlong> {
        let asr: String = env.get_string(&asr)?.into();
        let vad: String = env.get_string(&vad)?.into();
        let lang: String = env.get_string(&lang)?.into();
        let (audio, input) = sync_channel(4);
        let text = spawn(move || run(&asr, &vad, &lang, threads.max(1) as usize, input));
        Ok(Box::into_raw(Box::new(Job { audio, text })) as jlong)
    })();
    throw(&mut env, result)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_marioleonardo_utilitymario_Asr_push(
    mut env: JNIEnv,
    _: JClass,
    job: jlong,
    pcm: JFloatArray,
) {
    // SAFETY: `job` arriva da `start` e resta valido fino a `finish`.
    let job = unsafe { &*(job as *const Job) };
    let result = (|| -> Fallible<()> {
        let mut chunk = vec![0f32; env.get_array_length(&pcm)? as usize];
        env.get_float_array_region(&pcm, 0, &mut chunk)?;
        // Se il thread è già uscito, l'errore vero lo riporta `finish`.
        let _ = job.audio.send(chunk);
        Ok(())
    })();
    throw(&mut env, result)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_marioleonardo_utilitymario_Asr_finish(
    mut env: JNIEnv,
    _: JClass,
    job: jlong,
) -> jstring {
    // SAFETY: `job` arriva da `start` e `finish` si chiama una volta sola.
    let Job { audio, text } = *unsafe { Box::from_raw(job as *mut Job) };
    drop(audio);
    let result = (|| -> Fallible<jstring> {
        let text = text.join().map_err(|_| "Trascrizione interrotta")??;
        Ok(env.new_string(text)?.into_raw())
    })();
    result.unwrap_or_else(|e| {
        let _ = env.throw_new("java/lang/IllegalStateException", e.to_string());
        std::ptr::null_mut()
    })
}
