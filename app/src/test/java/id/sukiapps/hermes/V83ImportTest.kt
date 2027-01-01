package id.sukiapps.hermes

import id.sukiapps.hermes.domain.importer.ClaudeImportCore
import org.junit.Assert.*
import org.junit.Test

class V83ImportTest {
    @Test fun aditifTidakMenimpa() {
        val old = listOf(ClaudeImportCore.Entry("memory/MEMORY.md", "lama"))
        val inc = listOf(
            ClaudeImportCore.Entry("memory/MEMORY.md", "baru beda"),
            ClaudeImportCore.Entry("chats/a.json", "lama"),
            ClaudeImportCore.Entry("secret/token.txt", "x"),
            ClaudeImportCore.Entry("notes/b.md", "ghp_12345678901234567890abcd")
        )
        val r = ClaudeImportCore.merge(old, inc, "Muse", "2027-01-01")
        assertEquals(1, r.added); assertEquals(1, r.duplicates); assertEquals(2, r.rejected)
        assertEquals("lama", r.merged[0].text)
        assertTrue(r.merged[1].name.contains("[impor Muse 2027-01-01]"))
    }
    @Test fun previewHitung() {
        val p = ClaudeImportCore.preview(listOf(
            ClaudeImportCore.Entry("chats/x.json", "halo"),
            ClaudeImportCore.Entry("memory/y.md", "ingat"),
            ClaudeImportCore.Entry("a.keystore", "bin")))
        assertEquals(1, p.chats); assertEquals(1, p.memories); assertEquals(1, p.rejected)
    }
    @Test fun risikoFallback() {
        assertEquals(2, id.sukiapps.hermes.domain.core.HermesCoreNative.riskClassify("hapus token"))
        assertEquals(0, id.sukiapps.hermes.domain.core.HermesCoreNative.riskClassify("baca file"))
    }
}
class V83RegistryTest {
    @org.junit.Test fun registrySatuSumberKebenaran() {
        val b = id.sukiapps.hermes.domain.AppCapabilities.promptBlock()
        org.junit.Assert.assertTrue(b.contains("REGISTRY RUNTIME"))
        org.junit.Assert.assertTrue(b.contains("DILARANG menyimpulkan kemampuan"))
        org.junit.Assert.assertTrue(b.contains("code85"))
    }
}
