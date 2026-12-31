package io.github.marioleonardo.utilitymario

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { TrialScreen() } } }
    }
}

@Composable
private fun TrialScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { ModelStore(File(context.filesDir, "models")) }
    var installed by remember { mutableStateOf(store.installed) }
    var busy by remember { mutableStateOf(false) }
    var lang by remember { mutableStateOf("it") }
    var output by remember { mutableStateOf("") }

    fun run(status: String, work: () -> String) {
        busy = true
        output = status
        scope.launch {
            output = withContext(Dispatchers.Default) {
                runCatching(work).getOrElse { "Errore: ${it.message ?: it}" }
            }
            installed = store.installed
            busy = false
        }
    }

    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) run("Trascrivo…") { trial(context, store, uri, lang) }
    }

    Column(
        Modifier.safeDrawingPadding().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Prova tecnica", style = MaterialTheme.typography.headlineSmall)
        if (installed) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("it", "en", "es", "pt").forEach {
                    FilterChip(selected = lang == it, onClick = { lang = it }, label = { Text(it) })
                }
            }
            Button(enabled = !busy, onClick = { picker.launch(arrayOf("audio/*", "application/ogg")) }) {
                Text("Scegli un vocale")
            }
            TextButton(enabled = !busy, onClick = { run("") { store.delete(); "Modello cancellato" } }) {
                Text("Cancella modello")
            }
        } else {
            Button(enabled = !busy, onClick = { run("Scarico…") { store.download(); "Modello pronto" } }) {
                Text("Scarica modello (34 MB)")
            }
        }
        SelectionContainer { Text(output) }
    }
}

private fun trial(context: Context, store: ModelStore, uri: Uri, lang: String): String {
    val start = SystemClock.elapsedRealtime()
    val pcm = decodeAudio(context, uri)
    val decoded = SystemClock.elapsedRealtime()
    val threads = Asr.fastCores()
    val text = Asr.transcribe(store.asr.path, store.vad.path, lang, pcm, threads)
    val end = SystemClock.elapsedRealtime()
    return """
        |$text
        |
        |Audio: ${pcm.size / SAMPLE_RATE} s
        |Decodifica: ${decoded - start} ms
        |Modello + trascrizione: ${end - decoded} ms ($threads thread)
        |RAM di picco dell'app: ${peakRamMb()} MB
    """.trimMargin()
}

private fun peakRamMb(): Int =
    File("/proc/self/status").readLines().first { it.startsWith("VmHWM") }
        .filter(Char::isDigit).toInt() / 1024
