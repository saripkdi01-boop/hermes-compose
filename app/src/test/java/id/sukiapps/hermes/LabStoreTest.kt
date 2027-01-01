package id.sukiapps.hermes

import id.sukiapps.hermes.domain.lab.LabBrief
import id.sukiapps.hermes.domain.lab.LabImage
import id.sukiapps.hermes.domain.lab.LabJobStatus
import id.sukiapps.hermes.domain.lab.LabStore
import id.sukiapps.hermes.domain.relay.RelayAgent
import id.sukiapps.hermes.domain.relay.RelayBus
import id.sukiapps.hermes.domain.tools.ToolRegistry
import id.sukiapps.hermes.domain.tools.ToolValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LabStoreTest {

    private fun tempDir(): File = Files.createTempDirectory("lab-test").toFile()

    @Test
    fun project_defaultIsolatedPerAccountAndPersistent() {
        val dir = tempDir()
        val lab = LabStore(dir)
        val a = lab.ensureDefaultProject("utama")
        assertEquals("Project Utama", a.name)
        val b = lab.addProject("kerja", "Project Kerja", "brief B")
        assertEquals(listOf("Project Utama"),
            lab.projects("utama").map { it.name })
        assertEquals(listOf("Project Kerja"),
            lab.projects("kerja").map { it.name })
        // Project akun B tidak bisa dipilih dari akun A.
        val rejected = runCatching { lab.selectProject("utama", b.id) }
        assertTrue(rejected.isFailure)
        val reopened = LabStore(dir)
        assertEquals(a.id, reopened.project("utama")?.id)
        assertEquals(b.id, reopened.project("kerja")?.id)
        assertTrue(File(dir, "lab.json").isFile)
    }

    @Test
    fun jobQueue_antiDobelRetryPersistensi() {
        val dir = tempDir()
        val lab = LabStore(dir)
        val job = lab.enqueue("utama", "tim-utama", "code",
            "buat komponen Sidebar", idempotencyKey = "job-key-1")
        val dup = lab.enqueue("utama", "tim-utama", "code",
            "buat komponen Sidebar", idempotencyKey = "job-key-1")
        assertEquals(job.id, dup.id)
        assertEquals(1, lab.jobs("utama").size)
        assertEquals("coder", job.role)
        // Offline: gagal dispatch -> kembali antre, lalu FAILED di batas.
        lab.markRunning("utama", job.id)
        assertEquals(LabJobStatus.QUEUED,
            lab.markFailed("utama", job.id, "offline")?.status)
        lab.markRunning("utama", job.id)
        lab.markFailed("utama", job.id, "offline")
        lab.markRunning("utama", job.id)
        val failed = lab.markFailed("utama", job.id, "offline")
        assertEquals(LabJobStatus.FAILED, failed?.status)
        assertEquals(3, failed?.attempts)
        assertTrue(lab.pendingJobs("utama").isEmpty())
        // Isolasi: job akun A tidak terlihat akun B.
        assertTrue(lab.jobs("kerja").isEmpty())
        val reopened = LabStore(dir)
        assertEquals(LabJobStatus.FAILED,
            reopened.job("utama", job.id)?.status)
    }

    @Test
    fun offlineQueue_onlineDispatchLogic() {
        val lab = LabStore(tempDir())
        // Backend belum diisi: job antre jujur.
        assertEquals("", lab.backend("utama").baseUrl)
        val j1 = lab.enqueue("utama", "tim-utama", "penpot",
            "board dashboard", idempotencyKey = "off-1")
        val j2 = lab.enqueue("utama", "tim-utama", "test",
            "tes https://contoh.id", idempotencyKey = "off-2")
        assertEquals(listOf(j1.id, j2.id),
            lab.pendingJobs("utama").map { it.id })
        assertEquals("designer", j1.role)
        assertEquals("tester", j2.role)
        // Backend online: dispatch sukses -> DONE + artifact hasil.
        lab.saveBackend("utama", "Bengkel", "http://127.0.0.1:8766/")
        lab.markBackend("utama", true, modelsText = "qwen3.5:4b")
        assertEquals(true, lab.backend("utama").online)
        assertTrue(lab.backend("utama").lastSeenAt > 0)
        lab.markRunning("utama", j1.id)
        lab.markDone("utama", j1.id, "board selesai")
        lab.addArtifact("utama", j1.projectId, "report",
            "Hasil job penpot", "board selesai", j1.id)
        assertEquals(listOf(j2.id), lab.pendingJobs("utama").map { it.id })
        assertEquals(1, lab.artifacts("utama", j1.projectId).size)
        // RUNNING sisa restart dipulihkan ke antrean.
        lab.markRunning("utama", j2.id)
        assertEquals(1, lab.recoverRunning("utama"))
        assertEquals(LabJobStatus.QUEUED,
            lab.job("utama", j2.id)?.status)
    }

    @Test
    fun designBrief_artifactAndDeterministicLabel() {
        val lab = LabStore(tempDir())
        val project = lab.ensureDefaultProject("utama")
        val brief = LabBrief.generate(project.name,
            "Aplikasi kasir UMKM offline")
        assertTrue(brief.contains("Aplikasi kasir UMKM offline"))
        assertTrue(brief.contains("bukan hasil model AI"))
        assertTrue(brief.contains("penpot_task"))
        val artifact = lab.addArtifact("utama", project.id, "prd",
            "Brief kasir", brief)
        assertEquals(64, artifact.sha256.length)
        assertTrue(artifact.size > 0)
        assertEquals(artifact.id,
            lab.artifacts("utama", project.id).first().id)
    }

    @Test
    fun imageMeta_realPngHeaderAndChecklist() {
        // PNG header minimal 1080x2400.
        val png = ByteArray(24)
        png[0] = 0x89.toByte(); png[1] = 'P'.code.toByte()
        png[2] = 'N'.code.toByte(); png[3] = 'G'.code.toByte()
        fun be32(o: Int, v: Int) {
            png[o] = (v shr 24).toByte(); png[o + 1] = (v shr 16).toByte()
            png[o + 2] = (v shr 8).toByte(); png[o + 3] = v.toByte()
        }
        be32(16, 1080); be32(20, 2400)
        val meta = LabImage.meta(png)
        assertEquals("PNG", meta.format)
        assertEquals(1080, meta.width)
        assertEquals(2400, meta.height)
        assertEquals("portrait", meta.aspect)
        val text = LabImage.checklist("layar.png", meta, "cek kontras")
        assertTrue(text.contains("1080x2400"))
        assertTrue(text.contains("TIDAK dikarang"))
    }

    @Test
    fun router_defaultsEditPersistentPerAccount() {
        val dir = tempDir()
        val lab = LabStore(dir)
        assertEquals("qwen3.5:4b", lab.router("utama")["designer"])
        assertEquals("qwen2.5-coder:7b", lab.router("utama")["coder"])
        assertEquals("qwen2.5-coder:1.5b",
            lab.router("utama")["autocomplete"])
        assertEquals("bge-m3", lab.router("utama")["embedding"])
        lab.setRouterModel("utama", "coder", "qwen3.5:9b")
        assertEquals("qwen2.5-coder:7b", lab.router("kerja")["coder"])
        val reopened = LabStore(dir)
        assertEquals("qwen3.5:9b", reopened.router("utama")["coder"])
    }

    @Test
    fun teamRoles_labFlowThroughRelay() {
        val bus = RelayBus(tempDir())
        // Peran Lab didaftarkan seperti labEnsureTeam di aplikasi.
        listOf(
            Triple("ux", "UX Researcher", "ux-researcher"),
            Triple("designer", "Designer", "designer"),
            Triple("reviewer", "Reviewer", "reviewer"),
            Triple("tester", "Tester", "tester")
        ).forEach { (id, name, role) ->
            bus.register(RelayAgent(id, name, role, "lab"))
        }
        val roles = bus.teamMembers().map { it.role }.toSet()
        assertTrue(roles.containsAll(
            setOf("ux-researcher", "designer", "coding", "reviewer", "tester")))
        // Alur relay brief -> desain -> kode -> review -> tes.
        var current = "brief kasir"
        for (member in listOf("ux", "designer", "coding", "reviewer", "tester")) {
            val msg = bus.send("hermes-main", member, "lab:relay", current)
            current = "hasil $member dari: ${msg.body}"
            bus.reply(msg.id, member, current)
        }
        assertTrue(current.contains("tester"))
        assertEquals(5, bus.inbox(limit = 50).size)
    }

    @Test
    fun tools_registeredAndGated() {
        val registry = ToolRegistry.hermesDefault()
        listOf("design_brief", "design_analyze", "penpot_task",
            "code_task", "ui_test").forEach {
            assertTrue(it, registry.spec(it)!!.requiresGate)
        }
        assertTrue(!registry.spec("model_status")!!.requiresGate)
        assertTrue(!registry.spec("project_status")!!.requiresGate)
        assertTrue(registry.validate("design_brief",
            mapOf("instruction" to "kasir UMKM")) is ToolValidation.Ok)
        assertTrue(registry.validate("code_task",
            mapOf("task" to "Sidebar.tsx")) is ToolValidation.Ok)
        assertTrue(registry.validate("ui_test",
            mapOf("url" to "https://contoh.id")) is ToolValidation.Ok)
        assertTrue(registry.validate("penpot_task",
            emptyMap()) is ToolValidation.Rejected)
    }
}
