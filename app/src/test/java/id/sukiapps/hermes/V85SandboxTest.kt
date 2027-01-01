package id.sukiapps.hermes

import id.sukiapps.hermes.domain.runtime.SandboxEngine
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class V85SandboxTest {
    @Test fun kebijakanRisiko() {
        assertEquals(0, SandboxEngine.policy("shell_run", "cat a.txt").risk)
        assertEquals(1, SandboxEngine.policy("shell_run", "mkdir baru").risk)
        assertEquals(2, SandboxEngine.policy("sql_run", "drop table x").risk)
        assertTrue(SandboxEngine.policy("python_run", "import urllib; urlopen").network)
        assertTrue(SandboxEngine.policy("python_run", "open('a','w')").needsCheckpoint)
    }
    @Test fun jaringanDefaultMati() {
        assertFalse(SandboxEngine.networkAllowed("https://evil.example/x", emptySet()))
        assertTrue(SandboxEngine.networkAllowed("https://api.github.com/x", setOf("api.github.com")))
        assertFalse(SandboxEngine.networkAllowed("https://api.github.com.evil.example/x", setOf("api.github.com")))
    }
    @Test fun checkpointRollback() {
        val root = Files.createTempDirectory("sb85").toFile()
        val dir = SandboxEngine.taskDir(root, "tugas 1/../x")
        assertTrue(dir.canonicalPath.startsWith(root.canonicalPath))
        File(dir, "a.txt").writeText("asli")
        val snap = File(root, "snap")
        assertEquals(1, SandboxEngine.checkpoint(dir, snap))
        File(dir, "a.txt").writeText("rusak"); File(dir, "b.txt").writeText("baru")
        assertTrue(SandboxEngine.rollback(dir, snap))
        assertEquals("asli", File(dir, "a.txt").readText())
        assertFalse(File(dir, "b.txt").exists())
    }
    @Test fun artefakHashDanBackendJujur() {
        val s = SandboxEngine.artifactSummary("hasil.txt", "halo")
        assertTrue(s.contains("sha256"))
        assertTrue(SandboxEngine.backendJobJson("build", "x").contains("QUEUED_BACKEND_BELUM_HIDUP"))
    }
}
