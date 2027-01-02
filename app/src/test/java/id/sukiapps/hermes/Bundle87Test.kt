package id.sukiapps.hermes

import id.sukiapps.hermes.domain.memory.MemorySearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Bundle87Test {
    @Test fun vectorCosineSimilarHigher() {
        val a = MemorySearch.embed("developer subsidi Kendari KPR")
        val b = MemorySearch.embed("KPR developer subsidi di Kendari")
        val c = MemorySearch.embed("resep masakan dapur bumbu")
        assertTrue(MemorySearch.cosine(a, b) > MemorySearch.cosine(a, c))
    }

    @Test fun workloadLightVsHeavy() {
        val core = id.sukiapps.hermes.domain.runtime.PromptQueueCore
        assertEquals(
            id.sukiapps.hermes.domain.runtime.Workload.LIGHT,
            core.workload("halo, apa kabar?")
        )
        assertEquals(
            id.sukiapps.hermes.domain.runtime.Workload.HEAVY,
            core.workload("implementasikan build APK dan audit database lengkap")
        )
        val ack = core.steerAck(
            id.sukiapps.hermes.domain.runtime.PromptJobKind.CORRECTION, 3
        )
        assertTrue(ack.contains("koreksi arah"))
        assertTrue(ack.contains("checkpoint"))
        assertTrue(ack.contains("3 job"))
    }

    @Test fun wasmSandboxAdd() {
        // (module (func (export "add") (param i32 i32) (result i32)
        //   local.get 0 local.get 1 i32.add))
        val bytes = byteArrayOf(
            0, 0x61, 0x73, 0x6d, 1, 0, 0, 0,
            1, 7, 1, 0x60, 2, 0x7f, 0x7f, 1, 0x7f,
            3, 2, 1, 0,
            7, 7, 1, 3, 0x61, 0x64, 0x64, 0, 0,
            10, 9, 1, 7, 0, 0x20, 0, 0x20, 1, 0x6a, 0x0b
        )
        val module = com.dylibso.chicory.wasm.Parser.parse(bytes)
        val instance = com.dylibso.chicory.runtime.Instance
            .builder(module).build()
        val result = instance.exports().function("add").apply(20, 22)
        assertEquals(42L, result[0])
    }
}
