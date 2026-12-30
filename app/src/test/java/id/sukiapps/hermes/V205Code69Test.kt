package id.sukiapps.hermes
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
class V205Code69Test {
    private fun src(p:String)=File("src/main/java/id/sukiapps/hermes/$p").readText()
    @Test fun brandPremium(){ val c=src("ui/theme/Color.kt")
        assertTrue(c.contains("0xFF070708")); assertTrue(c.contains("0xFFD9A441")) }
    @Test fun konektorPythonApprovalBackup(){
        assertTrue(src("ui/agenthub/AgentHubScreen.kt").contains("Konektor"))
        assertTrue(src("ui/agenthub/RuntimeSections.kt").contains("Python lewat chat"))
        assertTrue(src("ui/agenthub/RuntimeSections.kt").contains("Playwright MCP"))
        assertTrue(src("ui/audit/PermissionGateDialog.kt").contains("Hermes Agent by SukiApps"))
        val b=src("util/BackupManager.kt")
        assertTrue(b.contains("checksum_sha256")); assertTrue(b.contains("rollback-"))
        assertTrue(b.contains("fun preview")) }
}
