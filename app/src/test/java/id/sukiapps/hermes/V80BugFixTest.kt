package id.sukiapps.hermes

import id.sukiapps.hermes.domain.runtime.ApprovalSummarizer
import id.sukiapps.hermes.domain.runtime.PythonRisk
import id.sukiapps.hermes.domain.runtime.RunWatchdog
import id.sukiapps.hermes.domain.support.SupportCore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Code80: regresi bug screenshot Vivo 1 Jan 2027 08.57-08.58. */
class V80BugFixTest {

    @Test
    fun runBasiLebihDari15MenitTerhenti() {
        val last = 1_000_000L
        assertFalse(RunWatchdog.isStale(last, last + 14 * 60_000L))
        assertTrue(RunWatchdog.isStale(last, last + 16 * 60_000L))
        // Audit 03.27 -> 08.58 = 331 menit: pasti basi.
        assertTrue(RunWatchdog.isStale(last, last + 331 * 60_000L))
        assertFalse(RunWatchdog.isStale(0L, last))
    }

    @Test
    fun heartbeatProsesLamaJadiNoticeTerhenti() {
        assertNull(RunWatchdog.recoveredNotice(0L, 0L, 10_000L))
        val notice = RunWatchdog.recoveredNotice(
            startedAt = 0L + 60_000L,
            lastActivityAt = 120_000L,
            now = 120_000L + 331 * 60_000L
        )
        assertTrue(notice!!.contains("terhenti"))
        assertTrue(notice.contains("331 menit"))
    }

    @Test
    fun ringkasanShellCatManusiawi() {
        val s = ApprovalSummarizer.summarize(
            "Baca file sandbox",
            "Jalankan shell_run?\ncat code69/hermes-compose/app/src/main/AndroidManifest.xml"
        )
        assertEquals("Izinkan membaca AndroidManifest.xml?", s.title)
        assertEquals("Baca saja", s.kind)
        assertTrue(s.target.endsWith("AndroidManifest.xml"))
    }

    @Test
    fun pythonScanBacaSajaBukanTinggi() {
        val code = "import os, re\nrx=re.compile(pat)\n" +
            "for dp,dn,fns in os.walk(root):\n" +
            "    with open(p,encoding='utf-8') as fh: hits.append(fh.read())"
        assertEquals("LOW", PythonRisk.level(code))
        assertEquals("MEDIUM", PythonRisk.level("open('x.txt','w').write('a')"))
        assertEquals("HIGH", PythonRisk.level("import subprocess; subprocess.run(['ls'])"))
        assertEquals("HIGH", PythonRisk.level("import urllib.request"))
    }

    @Test
    fun judulDukungHermesTanpaEmoji() {
        assertEquals("Dukung Hermes", SupportCore.TITLE)
    }
}
