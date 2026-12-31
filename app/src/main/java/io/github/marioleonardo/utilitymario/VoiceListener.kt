package io.github.marioleonardo.utilitymario

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.io.File
import java.util.concurrent.Executors

private const val CHANNEL = "transcripts"
private const val DOWNLOAD_WAIT = 60_000L
private const val SHORT_WAIT = 4_000L
private const val MARGIN = 60_000L
private const val SHORT_MARGIN = 10_000L
private const val WORK_LIMIT = 10 * 60_000L

/** Si sveglia con le notifiche di WhatsApp e trascrive i vocali. */
class VoiceListener : NotificationListenerService() {
    private val worker = Executors.newSingleThreadExecutor()
    private val lastSeen = mutableMapOf<String, Long>()
    private val store by lazy { Store.get(this) }

    override fun onListenerConnected() {
        connected = true
        store.log("ascolto attivo")
    }

    override fun onListenerDisconnected() {
        connected = false
        store.log("ascolto fermo")
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notes = VoiceNotes.of(sbn.packageName) ?: return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val messages = newMessages(sbn)
        if (messages.isEmpty() || !store.enabled) return
        store.log("${messages.size} messaggi nuovi, ${messages.count { it.voice }} vocali")
        if (!store.models.installed) return store.log("manca il modello")
        // Se il testo non dice "vocale" basta un'occhiata veloce: WhatsApp può cambiarlo.
        val jobs = messages.filter { it.voice }.ifEmpty { messages.takeLast(1) }
        jobs.forEach { message ->
            // Senza wakelock il telefono può riaddormentarsi a metà lavoro.
            val lock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "utilityMario:vocale")
            lock.acquire(WORK_LIMIT)
            worker.execute {
                try {
                    handle(notes, message, sbn.postTime)
                } catch (e: Exception) {
                    store.log("errore: ${e.message ?: e}")
                } finally {
                    if (lock.isHeld) lock.release()
                }
            }
        }
    }

    private class Incoming(val who: String, val voice: Boolean)

    /** Solo i messaggi nuovi: WhatsApp ripubblica anche quelli già visti. */
    private fun newMessages(sbn: StatusBarNotification): List<Incoming> {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "Vocale"
        @Suppress("DEPRECATION")
        val messages = Notification.MessagingStyle.Message
            .getMessagesFromBundleArray(extras.getParcelableArray(Notification.EXTRA_MESSAGES))
        if (messages.isEmpty()) {
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)
            val new = lastSeen.put(sbn.key, sbn.notification.`when`) != sbn.notification.`when`
            return if (new) listOf(Incoming(title, isVoiceNote(text))) else emptyList()
        }
        val seen = lastSeen[sbn.key] ?: (messages.last().timestamp - 1)
        lastSeen[sbn.key] = maxOf(seen, messages.last().timestamp)
        val group = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
        return messages.filter { it.timestamp > seen }.map {
            val sender = it.senderPerson?.name
            Incoming(if (group != null && sender != null) "$sender · $group" else title, isVoiceNote(it.text))
        }
    }

    private fun handle(notes: VoiceNotes, message: Incoming, posted: Long) {
        val file = if (message.voice) waitForFile(notes, posted - MARGIN, DOWNLOAD_WAIT)
        else waitForFile(notes, posted - SHORT_MARGIN, SHORT_WAIT)
        if (file == null) {
            if (message.voice) store.log("file non trovato: ${notes.describe()}")
            return
        }
        store.markDone(file.name)
        store.log("trascrivo")
        val text = Asr.transcribe(this, store.models, Uri.fromFile(file), store.lang)
            .ifEmpty { "(nessuna parola riconosciuta)" }
        val transcript = Transcript(message.who, System.currentTimeMillis(), text)
        store.add(transcript)
        notify(transcript)
        store.log("fatto")
    }

    /** Aspetta che il file ci sia e abbia smesso di crescere. */
    private fun waitForFile(notes: VoiceNotes, since: Long, wait: Long): File? {
        val deadline = System.currentTimeMillis() + wait
        var last: Pair<File, Long>? = null
        while (System.currentTimeMillis() < deadline) {
            val now = notes.next(since, store.done.toSet())?.let { it to it.length() }
            if (now != null && now == last) return now.first
            last = now
            Thread.sleep(1000)
        }
        return null
    }

    private fun notify(transcript: Transcript) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Trascrizioni", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            transcript.time.toInt(),
            Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_voice)
                .setContentTitle(transcript.who)
                .setContentText(transcript.text)
                .setStyle(Notification.BigTextStyle().bigText(transcript.text))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    companion object {
        private var connected = false

        /** Dopo un aggiornamento Android a volte non ricollega il servizio da solo. */
        fun reconnect(context: Context) {
            val name = ComponentName(context, VoiceListener::class.java)
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!connected && manager.isNotificationListenerAccessGranted(name)) requestRebind(name)
        }
    }
}
