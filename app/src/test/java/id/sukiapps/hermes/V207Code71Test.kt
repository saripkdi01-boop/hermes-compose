package id.sukiapps.hermes
import id.sukiapps.hermes.domain.SandboxLimits
import id.sukiapps.hermes.domain.tools.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
class V207Code71Test{
 @Test fun limits500(){assertEquals(500,SandboxLimits.TOOL_ROUNDS);assertEquals(500,ToolLoopGuard.DEFAULT_MAX_ROUNDS)}
 @Test fun tools(){val r=ToolRegistry.hermesDefault()
  listOf("shell_run","js_run","sql_run","subagent_parallel","a2a_fanout","checkpoint_save","browser_verify").forEach{assertTrue(it,r.spec(it)!!.requiresGate)}
  assertNotNull(r.spec("checkpoint_resume"));assertNotNull(r.spec("observability_status"))}
 @Test fun durableDocs(){assertTrue(File("../docs/CODE71-DURABLE.md").exists()||File("docs/CODE71-DURABLE.md").exists())}
}
