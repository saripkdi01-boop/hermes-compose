package id.sukiapps.hermes

import id.sukiapps.hermes.data.agenthub.SearchProvider
import id.sukiapps.hermes.data.agenthub.searchSearxng
import id.sukiapps.hermes.data.agenthub.searchWithFallback
import id.sukiapps.hermes.domain.phase23.ResearchSource
import id.sukiapps.hermes.domain.Prefs
import id.sukiapps.hermes.domain.planning.PlanBuilder
import id.sukiapps.hermes.domain.planning.PlanningEngine
import id.sukiapps.hermes.domain.planning.StepExecutor
import id.sukiapps.hermes.domain.planning.StepStatus
import id.sukiapps.hermes.domain.tools.ToolRisk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Putaran2Test {
    @Test fun presetJerouter() {
        assertEquals("deepseek-1214-unrestricted", Prefs.MODEL_AGENT)
        assertEquals("sensenova-6.9-flash-unrestricted", Prefs.MODEL_FAST)
        assertTrue(Prefs.DEFAULT_BASE.contains("jerouter"))
    }

    @Test fun planDariGoalUrlDanRiset() {
        val plan = PlanBuilder.fromGoal(
            "Riset https://example.com/artikel lalu bandingkan")
        assertEquals(null, plan.validate())
        assertTrue(plan.steps.any { it.action.startsWith("web_fetch:") })
        assertTrue(plan.steps.any { it.action.startsWith("verify:") })
        assertTrue(plan.steps.size <= 8)
    }

    @Test fun planWriteButuhIzinDitolakTidakJalan() = runBlocking {
        val plan = PlanBuilder.fromGoal("Tulis dan simpan laporan")
        assertTrue(plan.steps.any { it.risk == ToolRisk.WRITE })
        var executedWrite = false
        val done = PlanningEngine.run(plan, StepExecutor { step ->
            if (step.risk == ToolRisk.WRITE) executedWrite = true
            "hasil ${step.id}"
        }) { false }
        assertEquals(false, executedWrite)
        assertTrue(done.steps.any {
            it.risk == ToolRisk.WRITE && it.status == StepStatus.SKIPPED
        })
    }

    @Test fun planVerifikasiButuhHasilSebelumnya() = runBlocking {
        val plan = PlanBuilder.fromGoal("Riset topik x")
        val done = PlanningEngine.run(plan, StepExecutor { "isi" }) { true }
        val verify = done.steps.first { it.action.startsWith("verify:") }
        assertTrue(verify.verified)
    }

    @Test fun parseSearchGenerikDanGuardUrl() {
        val json = """{"results":[
            {"title":"A","url":"https://example.com/a","snippet":"s"},
            {"title":"B","url":"http://localhost/admin","snippet":"x"}
        ]}"""
        val out = SearchProvider.parseResults(json)
        assertEquals(1, out.size)
        assertEquals("A", out[0].title)
    }

    @Test fun searchTanpaProviderJujur() = runBlocking {
        val r = SearchProvider.search(null, null, "apa pun")
        assertTrue(r.isFailure)
        assertTrue(r.exceptionOrNull()!!.message!!.contains("belum dikonfigurasi"))
    }

    @Test fun searxngTanpaUrlJujur() = runBlocking {
        val r = SearchProvider.searchSearxng("", "q")
        assertTrue(r.isFailure)
    }

    @Test fun fallbackSearchLanjutProviderBerikutnya() = runBlocking {
        val r = SearchProvider.searchWithFallback(listOf(
            { Result.failure(IllegalStateException("kuota habis")) },
            { Result.success(listOf(
                ResearchSource("S", "https://example.com", "x"))) }
        ))
        assertTrue(r.isSuccess)
        assertEquals(1, r.getOrNull()!!.size)
    }
}
