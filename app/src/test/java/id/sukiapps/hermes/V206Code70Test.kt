package id.sukiapps.hermes
import id.sukiapps.hermes.domain.SandboxLimits
import id.sukiapps.hermes.domain.bridge.Bridge
import id.sukiapps.hermes.domain.tools.ToolRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
class V206Code70Test{
 @Test fun limits(){assertEquals(200,SandboxLimits.TOOL_ROUNDS);assertEquals(100,SandboxLimits.BACKEND_TOOLS)
  assertEquals(600,Bridge.SANDBOX_CPU_SECONDS);assertEquals(1800,Bridge.SANDBOX_TIMEOUT_SECONDS)
  assertEquals(200_000,SandboxLimits.DISPLAY_CHARS);assertEquals(100,SandboxLimits.RESULT_FILE_MB)}
 @Test fun manusA2a(){val r=ToolRegistry.hermesDefault()
  assertTrue(r.spec("manus_task")!!.requiresGate);assertNotNull(r.spec("a2a_card"))
  val src=File("src/main/java/id/sukiapps/hermes/data/connectors/ManusConnector.kt").readText()
  assertTrue(src.contains("api.manus.ai/v2/task.create"));assertTrue(src.contains("x-manus-api-key"))}
}
