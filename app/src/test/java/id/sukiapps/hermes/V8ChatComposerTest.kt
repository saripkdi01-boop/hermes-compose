package id.sukiapps.hermes

import id.sukiapps.hermes.domain.chat.ComposerCore
import id.sukiapps.hermes.domain.chat.MessageActionsCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V8ChatComposerTest {

    @Test fun reaksiToggle() {
        assertEquals("❤️", MessageActionsCore.toggleReaction(null, "❤️"))
        assertNull(MessageActionsCore.toggleReaction("❤️", "❤️"))
        assertEquals("🔥", MessageActionsCore.toggleReaction("❤️", "🔥"))
        assertTrue(MessageActionsCore.REACTIONS.size >= 6)
    }

    @Test fun hapusHanyaPesanSendiri() {
        assertTrue(MessageActionsCore.canDelete("user"))
        assertFalse(MessageActionsCore.canDelete("assistant"))
    }

    @Test fun replyForwardExcerpt() {
        assertEquals(
            "Diteruskan dari Hermes",
            MessageActionsCore.forwardLabel("assistant")
        )
        assertEquals(
            "Diteruskan dari Anda",
            MessageActionsCore.forwardLabel("user")
        )
        assertTrue(
            MessageActionsCore.replyPrompt("Hermes", "halo", "siap")
                .contains("Membalas Hermes")
        )
        assertTrue(
            MessageActionsCore.excerpt("a".repeat(200)).length <= 121
        )
    }

    @Test fun composerRecordingState() {
        assertEquals(
            ComposerCore.RecordState.RECORDING,
            ComposerCore.nextOnMic(ComposerCore.RecordState.IDLE)
        )
        assertEquals(
            ComposerCore.RecordState.STOPPED,
            ComposerCore.nextOnMic(ComposerCore.RecordState.RECORDING)
        )
        assertEquals("0:00", ComposerCore.formatTimer(0))
        assertEquals("1:05", ComposerCore.formatTimer(65))
        assertEquals("10:00", ComposerCore.formatTimer(600))
    }

    @Test fun attachmentKindDanWaveform() {
        assertEquals(
            ComposerCore.AttachKind.VIDEO,
            ComposerCore.kindOf("video/mp4", "a.mp4")
        )
        assertEquals(
            ComposerCore.AttachKind.AUDIO,
            ComposerCore.kindOf(null, "voice.m4a")
        )
        assertEquals(
            ComposerCore.AttachKind.IMAGE,
            ComposerCore.kindOf("image/jpeg", "a.jpg")
        )
        assertEquals(
            ComposerCore.AttachKind.FILE,
            ComposerCore.kindOf("application/pdf", "a.pdf")
        )
        for (i in 0..17) {
            val h = ComposerCore.waveHeight(20000, i)
            assertTrue(h in 0.12f..1f)
        }
    }

    @Test fun wiringV8Terpasang() {
        val root = File("src/main/java/id/sukiapps/hermes")
        fun read(p: String) = File(root, p).readText()
        val bubble = read("ui/chat/MessageBubble.kt")
        for (label in listOf(
            "Balas", "Salin", "Pilih teks", "Bagikan",
            "Teruskan", "Hapus pesan?"
        )) assertTrue(label, bubble.contains(label))
        assertTrue(bubble.contains("REACTIONS"))
        assertTrue(bubble.contains("SelectionContainer"))
        val input = read("ui/chat/InputBar.kt")
        assertTrue(input.contains("MediaRecorder"))
        assertTrue(input.contains("Buang rekaman"))
        assertTrue(input.contains("Kirim rekaman"))
        assertTrue(input.contains("onPickVideo"))
        assertTrue(input.contains("RECORD_AUDIO"))
        val db = read("data/local/HermesDatabase.kt")
        assertTrue(db.contains("MIGRATION_8_9"))
        assertTrue(db.contains("version = 9"))
    }
}
