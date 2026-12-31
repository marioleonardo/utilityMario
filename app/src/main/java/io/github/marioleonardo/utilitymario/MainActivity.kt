package io.github.marioleonardo.utilitymario

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    // I permessi si danno fuori dall'app: al ritorno vanno riletti.
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { MainScreen(resumes) } } }
    }

    override fun onResume() {
        super.onResume()
        resumes++
        VoiceListener.reconnect(this)
    }
}

@Composable
private fun MainScreen(resumes: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { Store.get(context) }
    val transcripts by store.transcripts.collectAsState()
    val diary by store.diary.collectAsState()
    var installed by remember { mutableStateOf(store.models.installed) }
    var enabled by remember { mutableStateOf(store.enabled) }
    var lang by remember { mutableStateOf(store.lang) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    fun run(message: String, work: () -> String) {
        busy = true
        status = message
        scope.launch {
            status = withContext(Dispatchers.IO) {
                runCatching(work).getOrElse { "Errore: ${it.message ?: it}" }
            }
            installed = store.models.installed
            busy = false
        }
    }

    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) run("Trascrivo…") {
            store.add(Transcript("File", System.currentTimeMillis(), Asr.transcribe(context, store.models, uri, lang)))
            ""
        }
    }

    LazyColumn(
        Modifier.safeDrawingPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Trascrivi i vocali", style = MaterialTheme.typography.headlineSmall)
                Switch(checked = enabled, onCheckedChange = { enabled = it; store.enabled = it })
            }
        }
        if (enabled) item { key(resumes) { Permissions() } }
        item {
            if (installed) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("it", "en", "es", "pt").forEach {
                        FilterChip(lang == it, { lang = it; store.lang = it }, { Text(it) })
                    }
                }
                TextButton({ picker.launch(arrayOf("audio/*", "application/ogg")) }, enabled = !busy) {
                    Text("Trascrivi un file")
                }
                TextButton({ run("") { store.models.delete(); "Modello cancellato" } }, enabled = !busy) {
                    Text("Cancella modello")
                }
            } else {
                Button({ run("Scarico…") { store.models.download(); "Modello pronto" } }, enabled = !busy) {
                    Text("Scarica modello (34 MB)")
                }
            }
            if (status.isNotEmpty()) Text(status)
        }
        items(transcripts) { TranscriptItem(it) }
        if (transcripts.isNotEmpty()) item {
            TextButton({ store.clear() }) { Text("Cancella trascrizioni") }
        }
        if (diary.isNotEmpty()) item {
            Text("Diario", style = MaterialTheme.typography.titleMedium)
            SelectionContainer { Text(diary.joinToString("\n"), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun TranscriptItem(transcript: Transcript) = Column {
    val time = DateUtils.getRelativeTimeSpanString(transcript.time)
    Text("${transcript.who} · $time", style = MaterialTheme.typography.labelMedium)
    SelectionContainer { Text(transcript.text) }
}

@Composable
private fun Permissions() = Column {
    val context = LocalContext.current
    val app = Uri.fromParts("package", context.packageName, null)
    val listener = ComponentName(context, VoiceListener::class.java)
    val manager = context.getSystemService(NotificationManager::class.java)
    var canNotify by remember { mutableStateOf(manager.areNotificationsEnabled()) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { canNotify = it }

    if (!manager.isNotificationListenerAccessGranted(listener)) {
        Button({
            context.open(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString()),
            )
        }) { Text("Consenti di leggere le notifiche") }
        Text(
            "Se Android lo blocca: Info app → ⋮ → Consenti impostazioni con restrizioni, poi riprova.",
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton({ context.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)) }) { Text("Info app") }
    }
    if (!Environment.isExternalStorageManager()) {
        Button({ context.open(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, app)) }) {
            Text("Consenti di leggere i vocali")
        }
    }
    if (!canNotify) {
        Button({
            if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else context.open(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }) { Text("Consenti di mostrare il testo") }
    }
}

private fun Context.open(intent: Intent) = startActivity(intent)
