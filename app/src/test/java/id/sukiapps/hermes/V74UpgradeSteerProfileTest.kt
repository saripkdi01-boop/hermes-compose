package id.sukiapps.hermes

import id.sukiapps.hermes.domain.runtime.ArtifactHash
import id.sukiapps.hermes.domain.runtime.GenerationToken
import id.sukiapps.hermes.domain.runtime.ProfileCore
import id.sukiapps.hermes.domain.runtime.SteeringCore
import id.sukiapps.hermes.domain.runtime.StripSize
import id.sukiapps.hermes.domain.runtime.UpgradePlan
import id.sukiapps.hermes.domain.runtime.UpgradeStage
import id.sukiapps.hermes.domain.runtime.UpgradeStateMachine
import id.sukiapps.hermes.domain.tools.ToolRegistry
import id.sukiapps.hermes.ui.chat.ToolStatusMapper
import id.sukiapps.hermes.ui.chat.ToolStripStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V74UpgradeSteerProfileTest {

    @Test fun stateMachineUpgrade() {
        assertTrue(UpgradeStateMachine.canTransition(
            UpgradeStage.PLAN, UpgradeStage.APPROVAL))
        assertTrue(UpgradeStateMachine.canTransition(
            UpgradeStage.APPROVAL, UpgradeStage.EXECUTE))
        assertTrue(UpgradeStateMachine.canTransition(
            UpgradeStage.BUILD, UpgradeStage.READY_TO_SEND))
        assertTrue(UpgradeStateMachine.canTransition(
            UpgradeStage.READY, UpgradeStage.ROLLED_BACK))
        assertFalse(UpgradeStateMachine.canTransition(
            UpgradeStage.PLAN, UpgradeStage.READY))
        assertFalse(UpgradeStateMachine.canTransition(
            UpgradeStage.APPROVAL, UpgradeStage.BUILD))
    }

    @Test fun manifestPatchUpgrade() {
        assertTrue(UpgradePlan(
            "Tool baru", "LOCAL_TOOL", listOf("tool.py"),
            listOf("sandbox"), listOf("compile")
        ).validate().isEmpty())
        assertTrue(UpgradePlan(
            "", "BEBAS", listOf("../evil.py"), emptyList(), emptyList()
        ).validate().size >= 3)
    }

    @Test fun hashArtifact() {
        val bytes = "hermes".toByteArray()
        val hash = ArtifactHash.sha256(bytes)
        assertEquals(64, hash.length)
        assertTrue(ArtifactHash.matches(bytes, hash))
        assertFalse(ArtifactHash.matches(bytes, "0".repeat(64)))
        assertFalse(ArtifactHash.matches(bytes, ""))
    }

    @Test fun steeringKonteksDipertahankan() {
        val merged = SteeringCore.mergePrompt(
            "Cari repo A2A", "Fokus Kotlin Android saja",
            listOf("repo_search" to true, "repo_info" to false)
        )
        assertTrue(merged.contains("Cari repo A2A"))
        assertTrue(merged.contains("Fokus Kotlin Android"))
        assertTrue(merged.contains("repo_search"))
        assertTrue(merged.contains("jangan ulangi"))
    }

    @Test fun tokenGenerasiHasilLamaDitolak() {
        val token = GenerationToken()
        val old = token.next()
        assertTrue(token.isCurrent(old))
        val fresh = token.next()
        assertFalse(token.isCurrent(old))
        assertTrue(token.isCurrent(fresh))
        token.invalidate()
        assertFalse(token.isCurrent(fresh))
    }

    @Test fun profilNamaAvatarReset() {
        assertTrue(ProfileCore.validateName("Zoro").isEmpty())
        assertTrue(ProfileCore.validateName("").isNotEmpty())
        assertTrue(ProfileCore.validateName("x".repeat(40)).isNotEmpty())
        assertEquals("Hermes", ProfileCore.normalized("  "))
        assertEquals("Nama Baru", ProfileCore.normalized("  Nama   Baru "))
        assertEquals("CUSTOM", ProfileCore.avatarState("/a.jpg", true, 100))
        assertEquals("DEFAULT", ProfileCore.avatarState("", false, 0))
        assertEquals("DEFAULT", ProfileCore.avatarState("/a.jpg", true, 0))
    }

    @Test fun stripDinamisKompak() {
        val small = StripSize.widthDp("Berpikir", null, 400)
        val big = StripSize.widthDp("Menggabungkan koreksi", "Putaran 8/8", 400)
        assertTrue(small in 150..300)
        assertTrue(big in 150..300)
        assertTrue(big >= small)
        assertEquals(36, StripSize.HEIGHT_DP)
        fun ev(name: String) = id.sukiapps.hermes.ui.chat.ToolEventUi(
            name, "RUNNING", false, 0, "Putaran 1/6", name
        )
        assertEquals(ToolStripStage.UPGRADE,
            ToolStatusMapper.stageFor(ev("self_upgrade_execute")))
        assertEquals(ToolStripStage.STEER,
            ToolStatusMapper.stageFor(ev("steer")))
    }

    @Test fun registryUpgradeGate() {
        val registry = ToolRegistry.hermesDefault()
        listOf("self_upgrade_plan", "self_upgrade_execute",
            "self_upgrade_status", "self_upgrade_rollback")
            .forEach { assertNotNull(it, registry.spec(it)) }
        assertTrue(registry.spec("self_upgrade_execute")!!.requiresGate)
        assertTrue(registry.spec("self_upgrade_rollback")!!.requiresGate)
        assertFalse(registry.spec("self_upgrade_plan")!!.requiresGate)
    }

    @Test fun headerTanpaStopDuplikat() {
        val main = File(
            "src/main/java/id/sukiapps/hermes/MainActivity.kt"
        ).readText()
        assertFalse(
            "Header tidak boleh punya ikon stop/pause duplikat",
            main.contains("Icons.Filled.Stop")
        )
        val input = File(
            "src/main/java/id/sukiapps/hermes/ui/chat/InputBar.kt"
        ).readText()
        assertTrue("Stop tunggal modern tetap di composer",
            input.contains("Hentikan") && input.contains("showStop"))
    }
}
