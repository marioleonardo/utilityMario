package io.github.marioleonardo.utilitymario

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceNotesTest {
    @get:Rule val dir = TemporaryFolder()

    private fun note(week: String, name: String, time: Long, bytes: Int = 1) {
        val folder = dir.root.resolve(week).apply { mkdirs() }
        folder.resolve(name).apply { writeBytes(ByteArray(bytes)); setLastModified(time) }
    }

    @Test fun recognizesVoiceNotes() {
        assertTrue(isVoiceNote("🎤 Messaggio vocale (0:12)"))
        assertTrue(isVoiceNote("Voice message"))
        assertFalse(isVoiceNote("Ti chiamo dopo"))
        assertFalse(isVoiceNote(null))
    }

    @Test fun picksOldestNewNote() {
        note("202652", "old.opus", 1_000)
        note("202652", "b.opus", 20_000)
        note("202653", "c.opus", 30_000)
        note("202653", "empty.opus", 15_000, bytes = 0)
        note("202653", "x.tmp", 16_000)
        val notes = VoiceNotes(dir.root)
        assertEquals("b.opus", notes.next(10_000, emptySet())?.name)
        assertEquals("c.opus", notes.next(10_000, setOf("b.opus"))?.name)
        assertNull(notes.next(10_000, setOf("b.opus", "c.opus")))
    }

    @Test fun findsNotesWhenWeekNumberRestarts() {
        for (week in listOf("202650", "202651", "202652")) {
            note(week, "$week.opus", 1_000)
            dir.root.resolve(week).setLastModified(1_000)
        }
        note("202601", "new.opus", 20_000)
        assertEquals("new.opus", VoiceNotes(dir.root).next(10_000, emptySet())?.name)
    }

    @Test fun missingFolder() = assertNull(VoiceNotes(dir.root.resolve("no")).next(0, emptySet()))
}
