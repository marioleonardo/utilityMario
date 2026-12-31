package io.github.marioleonardo.utilitymario

import android.content.Context
import android.net.Uri
import java.io.File

object Asr {
    init { System.loadLibrary("utilitymario") }

    @JvmStatic private external fun start(asr: String, vad: String, lang: String, threads: Int): Long
    @JvmStatic private external fun push(job: Long, pcm: FloatArray)
    @JvmStatic private external fun finish(job: Long): String

    /** Uno alla volta: ogni modello caricato occupa circa 100 MB. */
    @Synchronized
    fun transcribe(context: Context, store: ModelStore, uri: Uri, lang: String): String {
        val job = start(store.asr.path, store.vad.path, lang, fastCores())
        val decoded = runCatching { decodeAudio(context, uri) { push(job, it) } }
        val text = runCatching { finish(job) }
        decoded.getOrThrow()
        return text.getOrThrow().trim()
    }

    /** Core del cluster più veloce: aggiungere quelli piccoli rallenta. */
    private fun fastCores(): Int {
        val capacity = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
            runCatching {
                File("/sys/devices/system/cpu/cpu$it/cpu_capacity").readText().trim().toInt()
            }.getOrNull()
        }
        val max = capacity.maxOrNull() ?: return 1
        return capacity.count { it * 10 >= max * 9 }
    }
}
