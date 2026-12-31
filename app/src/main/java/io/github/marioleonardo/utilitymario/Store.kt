package io.github.marioleonardo.utilitymario

import android.content.Context
import androidx.core.content.edit
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class Transcript(val who: String, val time: Long, val text: String)

/** Impostazioni e ultime trascrizioni, solo sul telefono. */
class Store private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "transcripts.json")

    val models = ModelStore(File(context.filesDir, "models"))
    val transcripts = MutableStateFlow(load())
    val diary = MutableStateFlow(prefs.getString("diary", null)?.lines().orEmpty())

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit { putBoolean("enabled", value) }

    var lang: String
        get() = prefs.getString("lang", null) ?: "it"
        set(value) = prefs.edit { putString("lang", value) }

    /** Nomi dei vocali già presi, per non trascriverli due volte. */
    val done: List<String> get() = prefs.getString("done", null)?.split('/').orEmpty()

    fun markDone(name: String) = prefs.edit { putString("done", (done + name).takeLast(200).joinToString("/")) }

    /** Ultimi passaggi, senza nomi né testi: serve a capire dove si ferma. */
    @Synchronized
    fun log(event: String) {
        val time = DateFormat.getTimeInstance().format(Date())
        diary.value = (listOf("$time ${event.replace('\n', ' ')}") + diary.value).take(40)
        prefs.edit { putString("diary", diary.value.joinToString("\n")) }
    }

    @Synchronized
    fun add(transcript: Transcript) = save((listOf(transcript) + transcripts.value).take(100))

    @Synchronized
    fun clear() = save(emptyList())

    private fun save(list: List<Transcript>) {
        val json = JSONArray(list.map { JSONObject().put("who", it.who).put("time", it.time).put("text", it.text) })
        file.writeText(json.toString())
        transcripts.value = list
    }

    private fun load(): List<Transcript> = runCatching {
        val json = JSONArray(file.readText())
        List(json.length()) {
            val o = json.getJSONObject(it)
            Transcript(o.getString("who"), o.getLong("time"), o.getString("text"))
        }
    }.getOrDefault(emptyList())

    companion object {
        private var instance: Store? = null

        @Synchronized
        fun get(context: Context) = instance ?: Store(context.applicationContext).also { instance = it }
    }
}
