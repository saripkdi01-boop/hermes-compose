package id.sukiapps.hermes

import id.sukiapps.hermes.domain.kabar.KabarEngine
import id.sukiapps.hermes.domain.kabar.KabarItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.3 Kabar: parser RSS/Atom/JSON, dedupe, kategori, cache, search. */
class V73KabarTest {

    private fun item(
        title: String, url: String, createdAt: Long = 1_000L,
        body: String = "", category: String = "Agentic AI"
    ) = KabarItem(
        id = url, source = "Tes", title = title, body = body, url = url,
        category = category, createdAt = createdAt,
        relevance = KabarEngine.relevance(title, body)
    )

    @Test
    fun parseRssMengambilJudulLinkTanggalDanKategori() {
        val xml = """
            <rss><channel>
            <item><title><![CDATA[AI Agent Baru untuk Android]]></title>
            <link>https://example.com/agent</link>
            <description>Ringkasan &amp; detail agentic AI Kotlin.</description>
            <pubDate>Wed, 30 Dec 2026 08:00:00 GMT</pubDate></item>
            <item><title>Tanpa link</title><description>x</description></item>
            </channel></rss>
        """.trimIndent()
        val items = KabarEngine.parseFeed(xml, "BBC Technology")
        assertEquals(1, items.size)
        assertEquals("AI Agent Baru untuk Android", items[0].title)
        assertEquals("https://example.com/agent", items[0].url)
        assertTrue(items[0].createdAt > 0L)
        assertEquals("Agentic AI", items[0].category)
        assertTrue(items[0].body.contains("Ringkasan & detail"))
    }

    @Test
    fun parseAtomArxivMengambilEntryLinkHref() {
        val xml = """
            <feed xmlns="http://www.w3.org/2005/Atom">
            <entry><id>http://arxiv.org/abs/2612.00001v1</id>
            <title>Multi-Agent Tool Calling</title>
            <summary>Paper tentang autonomous agent.</summary>
            <published>2026-12-29T10:00:00Z</published>
            <link href="https://arxiv.org/abs/2612.00001v1" rel="alternate"/>
            </entry></feed>
        """.trimIndent()
        val items = KabarEngine.parseFeed(xml, "arXiv")
        assertEquals(1, items.size)
        assertEquals("https://arxiv.org/abs/2612.00001v1", items[0].url)
        assertEquals("Agentic AI", items[0].category)
    }

    @Test
    fun parseHackerNewsJson() {
        val json = """
            {"hits":[{"title":"Show HN: Agentic coding tool",
            "url":"https://example.com/tool","points":42,"num_comments":7,
            "created_at_i":1767000000,"objectID":"123"}]}
        """.trimIndent()
        val items = KabarEngine.parseHackerNews(json)
        assertEquals(1, items.size)
        assertEquals("Hacker News", items[0].source)
        assertTrue(items[0].body.contains("42 poin"))
        assertEquals(1767000000000L, items[0].createdAt)
    }

    @Test
    fun parseGitHubReposJsonDenganLisensi() {
        val json = """
            {"items":[{"full_name":"a2aproject/A2A","name":"A2A",
            "html_url":"https://github.com/a2aproject/A2A",
            "description":"Agent2Agent protocol","language":"Python",
            "stargazers_count":1000,"pushed_at":"2026-12-30T01:00:00Z",
            "license":{"spdx_id":"Apache-2.0"}}]}
        """.trimIndent()
        val items = KabarEngine.parseGitHubRepos(json)
        assertEquals(1, items.size)
        assertTrue(items[0].body.contains("Apache-2.0"))
        assertEquals("Agentic AI", items[0].category)
    }

    @Test
    fun dedupeUrlUtmDanMergeCacheTanpaDuplikat() {
        val lama = item("Agent", "https://example.com/a?utm_source=x", 100L)
        val baru = item("Agent", "https://example.com/a", 200L)
        val lain = item("Kotlin", "https://example.com/b", 150L)
        val merged = KabarEngine.merge(listOf(lama, lain), listOf(baru))
        assertEquals(2, merged.size)
        assertEquals(200L, merged.first { it.url.endsWith("/a") }.createdAt)
        // Urut terbaru.
        assertEquals(200L, merged[0].createdAt)
    }

    @Test
    fun kategoriDanRelevansiHermes() {
        assertEquals(
            "Keamanan AI",
            KabarEngine.classify("Prompt injection security", "")
        )
        assertEquals(
            "Android/Kotlin",
            KabarEngine.classify("Jetpack Compose update", "Kotlin")
        )
        assertTrue(
            KabarEngine.relevance("Agentic AI Android Kotlin", "MCP tool calling") >
                KabarEngine.relevance("Berita umum", "cuaca hari ini")
        )
    }

    @Test
    fun cacheBasiTigaJam() {
        val now = 10_000_000_000L
        assertTrue(KabarEngine.isStale(0L, now))
        assertFalse(KabarEngine.isStale(now - 60_000L, now))
        assertTrue(KabarEngine.isStale(now - KabarEngine.CACHE_TTL_MS - 1, now))
    }

    @Test
    fun searchLokalDanFilterKategori() {
        val items = listOf(
            item("Agent Android", "https://e.com/1", body = "Kotlin"),
            item(
                "Model baru", "https://e.com/2",
                body = "LLM", category = "Model AI"
            )
        )
        assertEquals(1, KabarEngine.search(items, "kotlin").size)
        assertEquals(1, KabarEngine.search(items, "", "Model AI").size)
        assertEquals(0, KabarEngine.search(items, "tidakada").size)
    }

    @Test
    fun waktuRelatifManusiawi() {
        val now = 10_000_000_000L
        assertEquals("baru saja", KabarEngine.relativeTime(now, now))
        assertEquals("2 jam lalu", KabarEngine.relativeTime(now - 2 * 3600_000L, now))
        assertEquals("3 hari lalu", KabarEngine.relativeTime(now - 3 * 86400_000L, now))
    }
}
