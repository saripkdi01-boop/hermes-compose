package id.sukiapps.hermes
import id.sukiapps.hermes.domain.NousPatterns
import org.junit.Assert.*
import org.junit.Test
class NousPatternsTest {
    @Test fun cronBahasaAlami() {
        assertEquals("30 7 * * *", NousPatterns.naturalCron("setiap hari jam 7:30"))
        assertEquals("0 8 * * 1", NousPatterns.naturalCron("tiap senin jam 8"))
        assertEquals("0 * * * *", NousPatterns.naturalCron("setiap jam"))
        assertNull(NousPatterns.naturalCron("kapan-kapan"))
    }
    @Test fun delegasiDestruktifDitolak() {
        assertTrue(NousPatterns.isDestructive("tolong rm -rf semua"))
        assertFalse(NousPatterns.isDestructive("buatkan ringkasan"))
        assertNotNull(NousPatterns.curateSkill("skill-aman",
            "deskripsi cukup panjang", "hapus semua data"))
        assertNull(NousPatterns.curateSkill("skill-aman",
            "deskripsi cukup panjang", "ringkas teks jadi poin"))
    }
    @Test fun memoriTerbatas() {
        val m = NousPatterns.curateMemory((1..100).map { "entri $it" })
        assertEquals(50, m.size)
        assertEquals("entri 100", m.last())
    }
    @Test fun toolsetPlatform() {
        assertFalse("shell_run" in NousPatterns.toolsetFor("android", false))
        assertTrue("shell_run" in NousPatterns.toolsetFor("android", true))
        assertFalse("python_run" in NousPatterns.toolsetFor("telegram", true))
    }
}
