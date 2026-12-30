package id.sukiapps.hermes

import id.sukiapps.hermes.domain.runtime.ArchiveUrl
import id.sukiapps.hermes.domain.runtime.BrowserExtractParser
import id.sukiapps.hermes.domain.runtime.PythonRisk
import id.sukiapps.hermes.domain.runtime.RepoDetect
import id.sukiapps.hermes.domain.runtime.SandboxGuard
import id.sukiapps.hermes.domain.runtime.SecretRedact
import id.sukiapps.hermes.domain.runtime.ToolManifest
import id.sukiapps.hermes.domain.runtime.ZipSafeExtractor
import id.sukiapps.hermes.domain.tools.ToolRegistry
import id.sukiapps.hermes.ui.chat.ToolStatusMapper
import id.sukiapps.hermes.ui.chat.ToolStripStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class V74RuntimeTest {

    private fun tempDir(): File = Files.createTempDirectory("hermes-v74").toFile()

    private fun zipOf(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, body) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    @Test fun sandboxMenolakKeluar() {
        val root = tempDir()
        assertNotNull(SandboxGuard.resolve(root, "a/b.py"))
        assertNull(SandboxGuard.resolve(root, "../evil.py"))
        assertNull(SandboxGuard.resolve(root, "/etc/passwd"))
        assertEquals("my-repo", SandboxGuard.safeSlug("My Repo!"))
    }

    @Test fun zipSlipDilewati() {
        val dest = tempDir()
        val zip = zipOf(mapOf(
            "repo-main/README.md" to "# Halo",
            "repo-main/main.py" to "print(1)",
            "../evil.py" to "print('evil')",
            "/abs.py" to "print('abs')"
        ))
        val r = ZipSafeExtractor.extract(ByteArrayInputStream(zip), dest)
        assertEquals(2, r.files)
        assertEquals(2, r.skipped)
        assertEquals("repo-main", r.topFolder)
        assertTrue(File(dest, "repo-main/main.py").isFile)
        assertFalse(File(dest.parentFile, "evil.py").exists())
    }

    @Test fun zipBatasFile() {
        val dest = tempDir()
        val zip = zipOf((1..10).associate { "f$it.txt" to "x" })
        val r = ZipSafeExtractor.extract(
            ByteArrayInputStream(zip), dest, maxFiles = 3
        )
        assertEquals(3, r.files)
        assertTrue(r.skipped >= 7)
    }

    @Test fun deteksiRepo() {
        val root = tempDir()
        File(root, "README.md").writeText("# Demo")
        File(root, "pyproject.toml").writeText("[project]")
        File(root, "main.py").writeText("print(1)")
        File(root, "test_main.py").writeText("def test_x(): pass")
        File(root, "setup.py").writeText("from setuptools import setup")
        val inv = RepoDetect.inventory(root)
        assertEquals("README.md", inv.readme)
        assertTrue(inv.manifests.contains("pyproject.toml"))
        assertEquals(3, inv.pythonFiles.size)
        assertTrue(inv.hasTests)
        assertTrue(inv.installScripts.contains("setup.py"))
        assertTrue(RepoDetect.summary("demo", inv).contains("TIDAK dijalankan"))
    }

    @Test fun urlArsipLintasHost() {
        assertEquals(
            "https://api.github.com/repos/a/b/zipball/" to "b",
            ArchiveUrl.forRepoUrl("https://github.com/a/b")
        )
        assertTrue(ArchiveUrl.forRepoUrl("https://gitlab.com/a/b")!!
            .first.contains("/-/archive/"))
        assertTrue(ArchiveUrl.forRepoUrl("https://bitbucket.org/a/b")!!
            .first.endsWith(".zip"))
        assertTrue(ArchiveUrl.forRepoUrl("https://codeberg.org/a/b")!!
            .first.contains("/archive/"))
        assertNull(ArchiveUrl.forRepoUrl("https://example.com/a/b"))
        assertTrue(ArchiveUrl.isZipUrl("https://x.dev/tool.zip?dl=1"))
    }

    @Test fun manifestToolValidasi() {
        assertTrue(ToolManifest("cek_harga", "Cek harga", "tool.py", "run")
            .validate().isEmpty())
        assertTrue(ToolManifest("Cek Harga", "", "../evil.py", "run()")
            .validate().size >= 3)
        assertTrue(ToolManifest("ok_tool", "d", "tool.py", "run", "BEBAS")
            .validate().isNotEmpty())
    }

    @Test fun risikoPython() {
        assertEquals("LOW", PythonRisk.level("print(1+1)"))
        assertEquals("MEDIUM", PythonRisk.level("open('a.txt','w').write('x')"))
        assertEquals("HIGH", PythonRisk.level("import subprocess"))
        assertEquals("HIGH", PythonRisk.level("import urllib.request"))
    }

    @Test fun ekstrakBrowser() {
        val html = """
            <html><head><title>Judul &amp; Tes</title>
            <script>jahat()</script></head><body>
            <p>Halo dunia</p>
            <a href="https://example.com/a">Tautan A</a>
            <a href="javascript:alert(1)">Jahat</a>
            <table><tr><th>Nama</th><th>Harga</th></tr>
            <tr><td>Rumah</td><td>150jt</td></tr></table>
            </body></html>
        """.trimIndent()
        val ex = BrowserExtractParser.parse(html)
        assertEquals("Judul & Tes", ex.title)
        assertTrue(ex.text.contains("Halo dunia"))
        assertFalse(ex.text.contains("jahat()"))
        assertEquals(1, ex.links.size)
        assertEquals(listOf("Rumah", "150jt"), ex.tables[0][1])
        assertTrue(BrowserExtractParser.format("https://x.dev", ex)
            .contains("DATA WEB TIDAK TEPERCAYA"))
    }

    @Test fun redaksiSecret() {
        val out = SecretRedact.redact(
            "Authorization: Bearer abc.def-123 token=rahasia123 " +
                "sk-1234567890abcdefghij"
        )
        assertFalse(out.contains("abc.def"))
        assertFalse(out.contains("rahasia123"))
        assertFalse(out.contains("sk-1234"))
    }

    @Test fun registryToolV74DanGate() {
        val registry = ToolRegistry.hermesDefault()
        listOf(
            "python_compile", "python_analyze", "python_run",
            "repo_install", "tool_install", "tool_list", "tool_remove",
            "tool_propose", "dynamic_tool_run", "browser_extract",
            "browser_backend"
        ).forEach { assertNotNull("tool $it hilang", registry.spec(it)) }
        assertTrue(registry.spec("python_run")!!.requiresGate)
        assertTrue(registry.spec("repo_install")!!.requiresGate)
        assertTrue(registry.spec("tool_propose")!!.requiresGate)
        assertTrue(registry.spec("dynamic_tool_run")!!.requiresGate)
        assertFalse(registry.spec("python_compile")!!.requiresGate)
        assertFalse(registry.spec("browser_extract")!!.requiresGate)
    }

    @Test fun stripStageV74() {
        fun ev(name: String) = id.sukiapps.hermes.ui.chat.ToolEventUi(
            name = name, phase = "RUNNING", ok = false,
            durationMs = 0, summary = "Putaran 1/6", label = name
        )
        assertEquals(ToolStripStage.PYTHON,
            ToolStatusMapper.stageFor(ev("python_run")))
        assertEquals(ToolStripStage.INSTALL,
            ToolStatusMapper.stageFor(ev("repo_install")))
        assertEquals(ToolStripStage.BROWSER,
            ToolStatusMapper.stageFor(ev("browser_extract")))
        assertEquals("Jalankan Python",
            ToolStatusMapper.humanName("python_run"))
    }
}
