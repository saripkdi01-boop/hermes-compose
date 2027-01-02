package id.sukiapps.hermes

import id.sukiapps.hermes.domain.Migration89
import id.sukiapps.hermes.domain.VersionRegistry
import id.sukiapps.hermes.domain.runtime.PromptJob
import id.sukiapps.hermes.domain.runtime.PromptJobStatus
import id.sukiapps.hermes.domain.runtime.PromptQueueStore
import id.sukiapps.hermes.domain.tools.ToolRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Code89Test {
    @Test fun versionRegistryFromBuildConfig() {
        val v = VersionRegistry.fromBuildConfig()
        assertEquals(89L, v.versionCode)
        assertTrue(v.versionName.startsWith("21.15"))
        assertEquals("21.15-code89", v.coreVersion)
    }
    @Test fun endUserToolsTanpaDeveloperOnly() {
        val all = ToolRegistry.hermesDefault().specs
        val user = ToolRegistry.filterForEdition(all, developer = false)
        assertTrue(user.none { it.name.startsWith("self_upgrade") })
        assertTrue(user.none { it.name == "shell_run" })
        assertTrue(user.none { it.name == "account_switch" })
        assertEquals(all.size,
            ToolRegistry.filterForEdition(all, developer = true).size)
    }
    @Test fun queuePersistenceRecoveryDanBackup() {
        val dir = Files.createTempDirectory("h89").toFile()
        val f = File(dir, "queue.json")
        val store = PromptQueueStore(f)
        store.save(listOf(PromptJob("1", 7, "kerja berat",
            status = PromptJobStatus.RUNNING, seq = 1)))
        // proses mati saat RUNNING -> PAUSED terlihat, tidak dobel
        val loaded = PromptQueueStore(f).load()
        assertEquals(1, loaded.size)
        assertEquals(PromptJobStatus.PAUSED, loaded[0].status)
        // file utama korup -> pulih dari .bak
        store.save(loaded)
        f.writeText("{korup")
        val recovered = PromptQueueStore(f).load()
        assertEquals(1, recovered.size)
    }
    @Test fun migrasiTerenkripsiRollbackTanpaSecret() {
        val base = Files.createTempDirectory("h89mig").toFile()
        File(base, "agent").mkdirs()
        File(base, "agent/SOUL.md").writeText("jiwa")
        File(base, "agent/api_key.txt").writeText("RAHASIA")
        File(base, "hermes-runtime").mkdirs()
        File(base, "hermes-runtime/queue.json").writeText("{}")
        val (payload, count) =
            Migration89.exportEncrypted(base, "passphrase-89")
        assertEquals(2, count)
        assertFalse(String(payload).contains("RAHASIA"))
        val target = Files.createTempDirectory("h89tgt").toFile()
        File(target, "agent").mkdirs()
        File(target, "agent/SOUL.md").writeText("lama")
        val (n, rb) = Migration89.importEncrypted(
            target, payload, "passphrase-89")
        assertEquals(2, n); assertTrue(rb.isFile)
        assertEquals("jiwa", File(target, "agent/SOUL.md").readText())
        assertFalse(File(target, "agent/api_key.txt").exists())
        Migration89.restoreRollback(target)
        assertEquals("lama", File(target, "agent/SOUL.md").readText())
        assertThrows(Exception::class.java) {
            Migration89.importEncrypted(target, payload, "salah-pass")
        }
    }
}
// (tes NousPatterns di kelas terpisah di bawah)
