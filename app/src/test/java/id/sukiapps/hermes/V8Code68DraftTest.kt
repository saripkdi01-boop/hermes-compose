package id.sukiapps.hermes

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class V8Code68DraftTest {
    private fun src(path: String) = File("src/main/java/id/sukiapps/hermes/$path").readText()

    @Test fun fileAgentOnlyInProfileAgentScreen() {
        assertFalse(src("ui/agenthub/AgentHubScreen.kt").contains("\"File Agent\""))
        assertTrue(src("ui/agent/AgentTabs.kt").contains("Semua File Agent"))
        assertTrue(src("ui/agent/AgentTabs.kt").contains("AgentFiles.listAll"))
    }

    @Test fun supportNotDuplicated() {
        assertFalse(src("ui/agenthub/AgentHubScreen.kt").contains("SupportCard("))
        val settings = src("ui/settings/SettingsScreen.kt")
        assertFalse(settings.contains("Tukarkan kode referal"))
        assertTrue(settings.indexOf("SupportCard(") > settings.indexOf("SectionLabel(\"Akun Anda\")"))
    }

    @Test fun compactStripAndComposerMarkers() {
        assertTrue(src("ui/chat/ToolStatusStrip.kt").contains("widthIn(min = 0.dp"))
        assertTrue(src("ui/chat/InputBar.kt").contains("shadowElevation = 2.dp")) // code82: shadow kaca maks 2dp, garis/panel tembus permukaan
        assertTrue(src("ui/chat/InputBar.kt").contains("heightIn(min = 40.dp"))
    }

    @Test fun codeBlockWrapsOnPhone() {
        val code = src("ui/chat/CodeBlock.kt")
        assertTrue(code.contains("softWrap = true"))
        assertTrue(code.contains("breakLongTokens(shown)"))
        assertFalse(code.contains("softWrap = false"))
    }
}
