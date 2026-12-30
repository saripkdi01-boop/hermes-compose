package id.sukiapps.hermes.data.remote

import id.sukiapps.hermes.data.connectors.WebFetchConnector
import id.sukiapps.hermes.data.local.FeedItemEntity
import id.sukiapps.hermes.domain.kabar.KabarEngine
import id.sukiapps.hermes.domain.kabar.KabarItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pengambil Kabar Hermes v7.3 — sinkron sumber publik + cache lokal.
 *
 * Sumber internasional terkenal via RSS/API publik resmi (tanpa key
 * berbayar, tanpa bypass blokir, hanya judul/ringkasan pendek +
 * atribusi + tautan asli; artikel penuh TIDAK disalin):
 * Hacker News Algolia, GitHub Search, arXiv, BBC Technology,
 * The Verge, Ars Technica, TechCrunch, MIT Technology Review,
 * Google AI Blog, OpenAI, Hugging Face, GitHub Blog, CNBC Indonesia.
 *
 * Sumber yang gagal/blokir dilaporkan jujur per nama; sumber lain
 * tetap jalan dan cache lama tidak dihapus.
 */
@Singleton
class RssFetcher @Inject constructor(
    private val web: WebFetchConnector
) {
    enum class Kind { FEED, HACKER_NEWS, GITHUB_REPOS }

    data class FeedDef(
        val url: String,
        val source: String,
        val topic: String = "",
        val kind: Kind = Kind.FEED,
        val limit: Int = 12
    )

    data class FetchResult(
        val items: List<FeedItemEntity>,
        val sourcesOk: List<String>,
        val sourcesFailed: List<String>
    )

    val feeds = listOf(
        FeedDef(
            "https://hn.algolia.com/api/v1/search_by_date" +
                "?query=agentic%20AI%20agent%20LLM&tags=story&hitsPerPage=20",
            "Hacker News", kind = Kind.HACKER_NEWS, limit = 20
        ),
        FeedDef(
            "https://api.github.com/search/repositories" +
                "?q=topic%3Aai-agents+OR+agentic+android+kotlin" +
                "&sort=updated&order=desc&per_page=15",
            "GitHub", kind = Kind.GITHUB_REPOS, limit = 15
        ),
        FeedDef(
            "https://export.arxiv.org/api/query" +
                "?search_query=cat%3Acs.AI+AND+all%3Aagent" +
                "&start=0&max_results=10&sortBy=submittedDate&sortOrder=descending",
            "arXiv", limit = 10
        ),
        FeedDef("https://feeds.bbci.co.uk/news/technology/rss.xml", "BBC Technology"),
        FeedDef("https://www.theverge.com/rss/index.xml", "The Verge"),
        FeedDef("https://feeds.arstechnica.com/arstechnica/index", "Ars Technica"),
        FeedDef("https://techcrunch.com/feed/", "TechCrunch"),
        FeedDef("https://www.technologyreview.com/feed/", "MIT Technology Review"),
        FeedDef("https://blog.google/technology/ai/rss/", "Google AI Blog"),
        FeedDef("https://openai.com/news/rss.xml", "OpenAI"),
        FeedDef("https://huggingface.co/blog/feed.xml", "Hugging Face"),
        FeedDef("https://github.blog/feed/", "GitHub Blog"),
        FeedDef("https://www.cnbcindonesia.com/tech/rss", "CNBC Indonesia")
    )

    suspend fun fetchAll(): List<FeedItemEntity> = fetchAllWithStatus().items

    /** Fetch paralel terbatas; timeout 12 dtk/sumber, anti spam jaringan. */
    suspend fun fetchAllWithStatus(): FetchResult = withContext(Dispatchers.IO) {
        val results = coroutineScope {
            feeds.map { def ->
                async {
                    val parsed = withTimeoutOrNull(12_000L) {
                        val raw = web.fetchRaw(def.url).getOrNull()
                            ?: return@withTimeoutOrNull null
                        parseSource(raw, def)
                    }
                    def.source to parsed
                }
            }.awaitAll()
        }
        val ok = results.filter { !it.second.isNullOrEmpty() }.map { it.first }
        val failed = results.filter { it.second.isNullOrEmpty() }.map { it.first }
        val merged = KabarEngine.dedupe(
            results.flatMap { it.second.orEmpty() }
                // Saring kabar generik yang tidak relevan ke Hermes.
                .filter { it.relevance >= 24 || it.source == "CNBC Indonesia" }
        )
        FetchResult(
            items = merged.map { it.toEntity() },
            sourcesOk = ok,
            sourcesFailed = failed
        )
    }

    internal fun parseSource(raw: String, def: FeedDef): List<KabarItem> =
        when (def.kind) {
            Kind.HACKER_NEWS -> KabarEngine.parseHackerNews(raw, def.limit)
            Kind.GITHUB_REPOS -> KabarEngine.parseGitHubRepos(raw, def.limit)
            Kind.FEED -> KabarEngine.parseFeed(raw, def.source, limit = def.limit)
        }

    /** Kompatibilitas pemanggil lama + tes parser RSS/Atom. */
    internal fun parseRss(xml: String, def: FeedDef): List<FeedItemEntity> =
        KabarEngine.parseFeed(xml, def.source, limit = 60).map { it.toEntity() }

    private fun KabarItem.toEntity(): FeedItemEntity = FeedItemEntity(
        id = id,
        source = source,
        title = title,
        body = body,
        url = url,
        topic = category,
        createdAt = createdAt
    )
}
