package io.github.marioleonardo.utilitymario

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

private const val CHANNEL = "transcripts"
private const val DOWNLOAD_WAIT = 60_000L
private const val MARGIN = 60_000L
private const val WORK_LIMIT = 10 * 60_000L

/** Si sveglia con le notifiche di WhatsApp e trascrive i vocali. */
class VoiceListener : NotificationListenerService() {
    private val worker = Executors.newSingleThreadExecutor()
    private val lastSeen = mutableMapOf<String, Long>()
    private val store by lazy { Store.get(this) }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notes = VoiceNotes.of(sbn.packageName) ?: return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val names = newVoices(sbn)
        if (!store.enabled || !store.models.installed) return
        names.forEach { who ->
            // Senza wakelock il telefono può riaddormentarsi a metà lavoro.
            val lock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "utilityMario:vocale")
            lock.acquire(WORK_LIMIT)
            worker.execute {
                try {
                    handle(notes, who, sbn.postTime - MARGIN)
                } catch (e: Exception) {
                    Log.w("utilityMario", "Vocale non trascritto", e)
                } finally {
                    if (lock.isHeld) lock.release()
                }
            }
        }
    }

    /** Chi ha mandato i vocali nuovi: WhatsApp ripubblica anche i messaggi già visti. */
    private fun newVoices(sbn: StatusBarNotification): List<String> {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: "Vocale"
        @Suppress("DEPRECATION")
        val messages = Notification.MessagingStyle.Message
            .getMessagesFromBundleArray(extras.getParcelableArray(Notification.EXTRA_MESSAGES))
        if (messages.isEmpty()) {
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)
            val new = lastSeen.put(sbn.key, sbn.notification.`when`) != sbn.notification.`when`
            return if (new && isVoiceNote(text)) listOf(title) else emptyList()
        }
        val seen = lastSeen[sbn.key] ?: (messages.last().timestamp - 1)
        lastSeen[sbn.key] = maxOf(seen, messages.last().timestamp)
        val group = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
        return messages.filter { it.timestamp > seen && isVoiceNote(it.text) }.map {
            val sender = it.senderPerson?.name
            if (group != null && sender != null) "$sender · $group" else title
        }
    }

    private fun handle(notes: VoiceNotes, who: String, since: Long) {
        val file = waitForFile(notes, since) ?: return
        store.markDone(file.name)
        val text = Asr.transcribe(this, store.models, Uri.fromFile(file), store.lang)
            .ifEmpty { "(nessuna parola riconosciuta)" }
        val transcript = Transcript(who, System.currentTimeMillis(), text)
        store.add(transcript)
        notify(transcript)
    }

    /** Aspetta che il file ci sia e abbia smesso di crescere. */
    private fun waitForFile(notes: VoiceNotes, since: Long): File? {
        val deadline = System.currentTimeMillis() + DOWNLOAD_WAIT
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
}
