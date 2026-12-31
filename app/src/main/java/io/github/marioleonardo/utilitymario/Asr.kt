package io.github.marioleonardo.utilitymario

import java.io.File

object Asr {
    init { System.loadLibrary("utilitymario") }

    @JvmStatic
    external fun transcribe(asr: String, vad: String, lang: String, pcm: FloatArray, threads: Int): String

    /** Core del cluster più veloce: aggiungere quelli piccoli rallenta. */
    fun fastCores(): Int {
        val capacity = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull {
            runCatching {
                File("/sys/devices/system/cpu/cpu$it/cpu_capacity").readText().trim().toInt()
            }.getOrNull()
        }
        val max = capacity.maxOrNull() ?: return 1
        return capacity.count { it * 10 >= max * 9 }
    }
}
