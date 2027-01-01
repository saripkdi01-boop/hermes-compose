package id.sukiapps.hermes

import id.sukiapps.hermes.domain.runtime.ShellEngine
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class V84ShellAdvancedTest {
    @Test fun pipelineTerstruktur() {
        val p = ShellEngine.parse("cat a.txt | grep halo | wc -l")
        assertTrue(p.ok); assertEquals(3, p.stages.size); assertEquals(0, p.risk)
    }
    @Test fun operatorPenyembunyiDitolak() {
        for (c in listOf("ls; rm x", "ls && cat x", "cat x > y", "echo \$(cat x)", "ls || pwd", "rm -rf x", "curl http://x"))
            assertFalse(c, ShellEngine.parse(c).ok)
    }
    @Test fun kutipDanPipaDiDalamKutip() {
        val p = ShellEngine.parse("grep 'a|b' file.txt | head -5")
        assertTrue(p.ok); assertEquals(2, p.stages.size)
        assertEquals("a|b", p.stages[0].argv[1])
    }
    @Test fun risikoTulisSedang() {
        assertEquals(1, ShellEngine.parse("mkdir baru").risk)
        assertEquals(1, ShellEngine.stageRisk("cp"))
        assertEquals(2, ShellEngine.stageRisk("rm"))
    }
    @Test fun pathKeluarSandboxDitolak() {
        val sb = File("/tmp/hermes-sandbox-test").apply { mkdirs() }
        assertNotNull(ShellEngine.pathsInsideSandbox(ShellEngine.parse("cat ../rahasia"), sb, sb))
        assertNotNull(ShellEngine.pathsInsideSandbox(ShellEngine.parse("cat /etc/passwd"), sb, sb))
        assertNull(ShellEngine.pathsInsideSandbox(ShellEngine.parse("cat sub/file.txt"), sb, sb))
    }
    @Test fun pratinjauDampak() {
        val t = ShellEngine.preview(ShellEngine.parse("cp a.txt b.txt"), File("/tmp/sb"))
        assertTrue(t.contains("TULIS")); assertTrue(t.contains("risiko"))
    }
    @Test fun builtinSesi() {
        for (c in listOf("cd sub", "export FOO=bar", "history", "jobs", "reset", "env"))
            assertTrue(c, ShellEngine.parse(c).ok)
    }
}
