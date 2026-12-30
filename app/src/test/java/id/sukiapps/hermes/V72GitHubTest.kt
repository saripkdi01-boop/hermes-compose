package id.sukiapps.hermes

import id.sukiapps.hermes.data.connectors.WebFetchConnector
import id.sukiapps.hermes.domain.tools.GitHubText
import id.sukiapps.hermes.domain.tools.GitHubUrl
import id.sukiapps.hermes.domain.tools.ToolRegistry
import id.sukiapps.hermes.ui.chat.ToolEventUi
import id.sukiapps.hermes.ui.chat.ToolStatusMapper
import id.sukiapps.hermes.ui.chat.ToolStripStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import id.sukiapps.hermes.util.TextWrap
import id.sukiapps.hermes.domain.tools.RepoUrl
import id.sukiapps.hermes.domain.tools.RepoHost
import id.sukiapps.hermes.domain.tools.GiantFile
import java.io.ByteArrayInputStream

class V72GitHubTest {
    @Test fun parseRepoTreeBlob() {
        val repo = GitHubUrl.parse("https://github.com/saripkdi01-boop/hermes-compose")!!
        assertEquals("saripkdi01-boop", repo.owner); assertEquals("hermes-compose", repo.repo)
        assertEquals("https://api.github.com/repos/saripkdi01-boop/hermes-compose", repo.apiUrl())
        val blob = GitHubUrl.parse("https://github.com/a/b/blob/main/app/src/Main.kt")!!
        assertEquals("main", blob.ref); assertEquals("app/src/Main.kt", blob.path)
        assertEquals("https://raw.githubusercontent.com/a/b/main/app/src/Main.kt", blob.rawUrl())
        val tree = GitHubUrl.parse("https://github.com/a/b/tree/main/app")!!
        assertTrue(tree.apiUrl().contains("/contents/app?ref=main"))
    }

    @Test fun webFetchRewriteGitHub() {
        assertEquals(
            "https://api.github.com/repos/saripkdi01-boop/hermes-compose",
            WebFetchConnector.rewriteGitHubUrl("https://github.com/saripkdi01-boop/hermes-compose"))
        assertEquals(
            "https://raw.githubusercontent.com/a/b/main/README.md",
            WebFetchConnector.rewriteGitHubUrl("https://github.com/a/b/blob/main/README.md"))
        assertEquals("https://example.com/x",
            WebFetchConnector.rewriteGitHubUrl("https://example.com/x"))
    }

    @Test fun largeAndNonHtmlTextAcceptedCapped() {
        val big = ByteArrayInputStream("x".repeat(600_000).toByteArray())
        val (bytes, truncated) = WebFetchConnector.readCapped(big, 512 * 1024)
        assertEquals(512 * 1024, bytes.size); assertTrue(truncated)
        assertTrue(WebFetchConnector.isTextContentType("text/plain; charset=utf-8"))
        assertTrue(WebFetchConnector.isTextContentType("text/markdown"))
        assertTrue(WebFetchConnector.isTextContentType("application/json"))
        assertFalse(WebFetchConnector.isTextContentType("image/png"))
        val md = WebFetchConnector.decodeTextBody("# Judul\n\nisi_kode", "text/markdown")
        assertTrue(md.contains("# Judul")); assertTrue(md.contains("isi_kode"))
        val json = WebFetchConnector.decodeTextBody("{\"a\":1}", "application/json")
        assertEquals("{\"a\":1}", json)
    }

    @Test fun tokenSanitizedAndFileCapped() {
        val out = GitHubText.sanitize("gagal token SECRET123 bocor", "SECRET123")
        assertFalse(out.contains("SECRET123"))
        val capped = GitHubText.cap("y".repeat(30_000))
        assertTrue(capped.contains("dipotong aman"))
        assertTrue(GitHubText.validPath("app/src/Main.kt"))
        assertFalse(GitHubText.validPath("../secret"))
    }

    @Test fun registryAndStripGitHub() {
        val names = ToolRegistry.hermesDefault().names()
        listOf("github_repos","github_repo","github_readme","github_tree",
            "github_file","github_build_status").forEach { assertTrue(it in names) }
        val ev = ToolEventUi("github_file", "RUNNING", false, 0, "", "Baca GitHub")
        assertEquals(ToolStripStage.GITHUB, ToolStatusMapper.stageFor(ev))
        assertEquals("Baca GitHub", ToolStripStage.GITHUB.label)
        assertEquals("Baca file GitHub", ToolStatusMapper.humanName("github_file"))
    }

    @Test fun wrapLongUrlAndTokens() {
        val url = "https://github.com/saripkdi01-boop/hermes-compose/blob/main/app/src/main/java/Main.kt"
        val wrapped = TextWrap.breakLongTokens(url)
        assertTrue(wrapped.contains("\u200B"))
        assertEquals(url, wrapped.replace("\u200B", ""))
        assertEquals("halo dunia", TextWrap.breakLongTokens("halo dunia"))
    }

    @Test fun writeToolsRequireGateAndVercelStrip() {
        val reg = ToolRegistry.hermesDefault()
        listOf("github_write_file","github_create_branch","github_create_issue",
            "github_create_pr","vercel_redeploy","vercel_promote","vercel_rollback")
            .forEach { assertTrue(it, reg.spec(it)!!.requiresGate) }
        listOf("vercel_projects","vercel_deployments","vercel_domains","vercel_logs")
            .forEach { assertFalse(it, reg.spec(it)!!.requiresGate) }
        val ev = ToolEventUi("vercel_deployments", "RUNNING", false, 0, "", "")
        assertEquals(ToolStripStage.VERCEL, ToolStatusMapper.stageFor(ev))
        val dep = ToolEventUi("vercel_redeploy", "RUNNING", false, 0, "", "")
        assertEquals(ToolStripStage.DEPLOY, ToolStatusMapper.stageFor(dep))
    }

    @Test fun repoUrlAllHosts() {
        assertEquals(RepoHost.GITLAB, RepoUrl.parse("https://gitlab.com/a/b/-/blob/main/README.md")!!.host)
        assertTrue(RepoUrl.parse("https://gitlab.com/a/b/-/blob/main/README.md")!!.fetchUrl().contains("/repository/files/README.md/raw"))
        assertEquals(RepoHost.BITBUCKET, RepoUrl.parse("https://bitbucket.org/a/b/src/main/README.md")!!.host)
        assertTrue(RepoUrl.parse("https://bitbucket.org/a/b/src/main/README.md")!!.fetchUrl().contains("api.bitbucket.org"))
        assertEquals(RepoHost.CODEBERG, RepoUrl.parse("https://codeberg.org/a/b/src/branch/main/README.md")!!.host)
        assertTrue(WebFetchConnector.rewriteGitHubUrl("https://codeberg.org/a/b").contains("codeberg.org/api/v1"))
    }

    @Test fun giantFileChunkRangeSearch() {
        assertEquals("bytes=10000000000-10000065535", GiantFile.rangeHeader(10_000_000_000L, 999_999))
        assertEquals(10_000_065_536L, GiantFile.nextOffset(10_000_000_000L, 65_536))
        val hits = GiantFile.searchLines(sequenceOf(0L to "halo", 5L to "target di sini"), "target", 10)
        assertEquals(1, hits.size); assertEquals(5L, hits[0].first)
        val names = ToolRegistry.hermesDefault().names()
        listOf("repo_search","repo_file","file_info","file_range","file_search").forEach { assertTrue(it in names) }
    }
}
