package id.sukiapps.hermes

import id.sukiapps.hermes.domain.chat.ComposerEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class V81ComposerTest {
    @Test fun tokenParity() {
        assertEquals(0, ComposerEngine.estimateTokens(""))
        assertEquals(1, ComposerEngine.estimateTokens("halo"))
        assertEquals(3, ComposerEngine.estimateTokens("halo dunia"))
        val s = ComposerEngine.stats("cek https://x.id/a dan `kode` @zoro /audit **penting**")
        assertEquals(1, s.links); assertEquals(1, s.code)
        assertEquals(1, s.mentions); assertEquals(1, s.shortcuts)
    }

    @Test fun shortcutMentionHistory() {
        val table = listOf("audit" to "Lakukan audit.\nDetail.")
        assertEquals("Lakukan audit.\nDetail.",
            ComposerEngine.expandShortcut("/audit", table))
        assertEquals("Lakukan audit.\nDetail.\n\nrepo x",
            ComposerEngine.expandShortcut("/audit repo x", table))
        assertEquals(listOf("Zoro", "Zara"),
            ComposerEngine.searchMentions("z", listOf("Zoro", "Franky", "Zara")))
        assertEquals(listOf("2", "1"), ComposerEngine.searchHistory(
            "audit repo", listOf("1" to "audit sekali", "2" to "audit audit repo")))
    }

    @Test fun draftAtomicAndCorruptRejected() {
        val dir = Files.createTempDirectory("draft").toFile()
        ComposerEngine.saveDraft(dir, "conv-7", "draft kerja\nbaris2")
        assertEquals("draft kerja\nbaris2", ComposerEngine.loadDraft(dir, "conv-7"))
        val f = File(dir, "draft-conv-7.txt")
        f.writeText(f.readText().replace("kerja", "korup"))
        assertEquals("", ComposerEngine.loadDraft(dir, "conv-7"))
        assertNull(ComposerEngine.draftDecode("bukan draft"))
        ComposerEngine.saveDraft(dir, "conv-8", "x")
        ComposerEngine.saveDraft(dir, "conv-8", "")
        assertEquals("", ComposerEngine.loadDraft(dir, "conv-8"))
    }

    @Test fun attachmentAndUndoRedo() {
        assertEquals(0, ComposerEngine.attachmentWarning(1024, "IMAGE"))
        assertEquals(1, ComposerEngine.attachmentWarning(11L * 1024 * 1024, "IMAGE"))
        assertEquals(2, ComposerEngine.attachmentWarning(60L * 1024 * 1024, "IMAGE"))
        assertEquals(1, ComposerEngine.attachmentWarning(60L * 1024 * 1024, "VIDEO"))
        val h = ComposerEngine.EditHistory()
        h.push("satu"); h.push("dua")
        assertTrue(h.canUndo)
        assertEquals("satu", h.undo())
        assertEquals("dua", h.redo())
    }
}
