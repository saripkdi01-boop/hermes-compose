package id.sukiapps.hermes

import id.sukiapps.hermes.domain.core.HermesCoreNative
import id.sukiapps.hermes.domain.multiagent.QuotaCalc
import id.sukiapps.hermes.domain.multiagent.SyncCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * code79 — paritas Kotlin vs Rust core. Di JVM host native tidak
 * termuat, jadi yang teruji jalur fallback Kotlin; vektor dan nilai
 * yang sama persis diuji di Rust (cargo test hermes-core), sehingga
 * perilaku kedua sisi terbukti sama. Di HP arm64 jalur Rust jalan.
 */
class V79RustCoreTest {

    @Test
    fun quotaParityValues() {
        assertEquals(null, QuotaCalc.usedPct(null, 100))
        assertEquals(null, QuotaCalc.usedPct(10, 0))
        assertEquals(25, QuotaCalc.usedPct(25, 100))
        assertEquals(100, QuotaCalc.usedPct(150, 100))
        assertEquals(10, QuotaCalc.remainingPct(90))
        assertFalse(QuotaCalc.nearLimit(84))
        assertTrue(QuotaCalc.nearLimit(85))
        assertTrue(HermesCoreNative.quotaShouldNotify(80, 86))
        assertFalse(HermesCoreNative.quotaShouldNotify(90, 91))
        assertTrue(HermesCoreNative.quotaShouldNotify(90, 96))
        assertFalse(HermesCoreNative.quotaShouldNotify(null, 50))
        assertTrue(HermesCoreNative.quotaShouldNotify(null, 90))
    }

    @Test
    fun relayStateMachineParity() {
        // 0 QUEUED, 1 SENT, 2 ACKED, 3 FAILED; event 0/1/2.
        assertEquals(1, HermesCoreNative.relayNextStatus(0, 0, 1))
        assertEquals(2, HermesCoreNative.relayNextStatus(1, 1, 1))
        assertEquals(0, HermesCoreNative.relayNextStatus(1, 2, 1))
        assertEquals(0, HermesCoreNative.relayNextStatus(1, 2, 2))
        assertEquals(3, HermesCoreNative.relayNextStatus(1, 2, 3))
        assertEquals(2, HermesCoreNative.relayNextStatus(2, 2, 9))
        assertEquals(3, HermesCoreNative.relayNextStatus(3, 1, 9))
    }

    @Test
    fun syncVectorSharedWithRust() {
        // Vektor sama di cargo test sync_roundtrip_and_kotlin_vector.
        val vector = "AAECAwQFBgcICQoL.Lo+bnPFJNqDgb+ppAqgEKRRwOfgXxeLZAlzsmbrPBcY="
        assertEquals("halo hermes rust", SyncCrypto.decrypt(vector, "secret-keyvault"))
        val payload = SyncCrypto.encrypt("catatan rahasia kerja", "secret-keyvault")
        assertFalse(payload.contains("catatan"))
        assertEquals("catatan rahasia kerja", SyncCrypto.decrypt(payload, "secret-keyvault"))
    }

    @Test
    fun nativeFallbackDoesNotCrash() {
        // Di host JVM .so Android tidak termuat; fallback harus jujur.
        assertTrue(HermesCoreNative.version().isNotBlank())
        if (!HermesCoreNative.available) {
            assertEquals("kotlin-fallback", HermesCoreNative.version())
            assertEquals(null, HermesCoreNative.syncEncrypt("x", "y"))
        }
    }
}
