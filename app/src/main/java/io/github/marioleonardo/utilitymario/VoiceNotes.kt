package io.github.marioleonardo.utilitymario

import android.os.Environment
import java.io.File

private val VOICE_TEXT = Regex("🎤|messaggio vocale|voice message", RegexOption.IGNORE_CASE)

fun isVoiceNote(text: CharSequence?) = text != null && VOICE_TEXT.containsMatchIn(text)

/**
 * Cartelle dei vocali: una sottocartella per settimana, es. `202652`.
 * Conta la data e non il nome: a fine anno la settimana può chiamarsi `202601`.
 */
class VoiceNotes(private val root: File) {
    /** Il vocale più vecchio arrivato da [since] in poi e non ancora in [done]. */
    fun next(since: Long, done: Set<String>): File? =
        root.listFiles(File::isDirectory).orEmpty()
            .sortedByDescending { it.lastModified() }.take(3)
            .flatMap { it.listFiles { f -> f.extension == "opus" }.orEmpty().toList() }
            .filter { it.name !in done && it.length() > 0 && it.lastModified() >= since }
            .minWithOrNull(compareBy({ it.lastModified() }, { it.name }))

    /** Cosa si vede nella cartella, per il diario. */
    fun describe(): String {
        val weeks = root.listFiles(File::isDirectory) ?: return "cartella dei vocali non leggibile"
        val newest = weeks.maxByOrNull { it.lastModified() } ?: return "nessuna cartella settimanale"
        val file = newest.listFiles().orEmpty().maxByOrNull { it.lastModified() }
            ?: return "cartella ${newest.name} vuota"
        val age = (System.currentTimeMillis() - file.lastModified()) / 1000
        return "in ${newest.name} l'ultimo file è .${file.extension}, di $age s fa"
    }

    companion object {
        private val folders = mapOf(
            "com.whatsapp" to "WhatsApp/Media/WhatsApp Voice Notes",
            "com.whatsapp.w4b" to "WhatsApp Business/Media/WhatsApp Business Voice Notes",
        )

        fun of(packageName: String): VoiceNotes? = folders[packageName]?.let {
            VoiceNotes(File(Environment.getExternalStorageDirectory(), "Android/media/$packageName/$it"))
        }
    }
}
