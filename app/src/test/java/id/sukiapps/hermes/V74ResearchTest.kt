package id.sukiapps.hermes

import id.sukiapps.hermes.domain.runtime.ResearchCore
import id.sukiapps.hermes.domain.runtime.ResearchRow
import id.sukiapps.hermes.domain.tools.ToolRegistry
import id.sukiapps.hermes.ui.chat.ToolStatusMapper
import id.sukiapps.hermes.ui.chat.ToolStripStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V74ResearchTest {

    @Test fun parseUrlsMultiDedupe() {
        val urls = ResearchCore.parseUrls(
            "https://a.dev/1\nhttps://b.dev/2, https://a.dev/1\nbukan url"
        )
        assertEquals(listOf("https://a.dev/1", "https://b.dev/2"), urls)
    }

    @Test fun ekstrakPerumahanJujur() {
        val row = ResearchCore.extractHousing(
            "Perumahan Subsidi Baruga",
            "Pengembang: PT Suki Properti. Alamat: Jl. Poros Kendari. " +
                "Harga Rp166 juta, tersedia 120 unit.",
            "https://contoh.dev/baruga", checkedAt = 0L
        )
        assertEquals("Perumahan Subsidi Baruga", row.name)
        assertTrue(row.developer.contains("PT Suki"))
        assertTrue(row.price.contains("166"))
        assertEquals("120", row.units)
        assertEquals("BELUM_TERVERIFIKASI", row.status)
        assertEquals("https://contoh.dev/baruga", row.source)
        val kosong = ResearchCore.extractHousing(
            "", "tidak ada data", "https://x.dev", 0L
        )
        assertEquals("", kosong.price)
        assertEquals("", kosong.developer)
    }

    @Test fun csvMarkdownDedupeSumber() {
        val rows = listOf(
            ResearchRow("A, B", "PT X", "Kendari", "Rp166 juta", "10",
                "https://a.dev", 0L, "BELUM_TERVERIFIKASI"),
            ResearchRow("Duplikat", "", "", "", "", "https://a.dev", 0L)
        )
        val csv = ResearchCore.toCsv(rows)
        assertTrue(csv.contains("\"A, B\""))
        assertEquals(2, csv.lines().size)
        val md = ResearchCore.toMarkdown(rows)
        assertTrue(md.contains("[sumber](https://a.dev)"))
        assertFalse(md.contains("Duplikat"))
    }

    @Test fun diffSnapshotSorotHarga() {
        val diff = ResearchCore.diffSnapshot(
            "Harga Rp150 juta\nInfo lama tetap\nStok 10 unit",
            "Harga Rp166 juta\nInfo lama tetap\nStok 8 unit\nBaris baru biasa"
        )
        assertTrue(diff.first().contains("Harga") || diff.first().contains("Stok"))
        assertFalse(diff.contains("Info lama tetap"))
    }

    @Test fun filterDanRegistryRiset() {
        val rows = listOf(
            ResearchRow("Baruga", "", "Kendari", "", "", "https://a.dev"),
            ResearchRow("Lain", "", "Makassar", "", "", "https://b.dev")
        )
        assertEquals(1, ResearchCore.filter(rows, "kendari").size)
        val registry = ToolRegistry.hermesDefault()
        listOf("research_collect", "research_export", "research_recheck")
            .forEach { assertNotNull(it, registry.spec(it)) }
        val ev = id.sukiapps.hermes.ui.chat.ToolEventUi(
            "research_collect", "RUNNING", false, 0, "Putaran 1/6", "x"
        )
        assertEquals(ToolStripStage.RESEARCH, ToolStatusMapper.stageFor(ev))
    }
}
