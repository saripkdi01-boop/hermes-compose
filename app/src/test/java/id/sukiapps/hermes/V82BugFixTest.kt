package id.sukiapps.hermes

import id.sukiapps.hermes.domain.chat.ChatLayoutCore
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V82BugFixTest {
    private val hour = 3_600_000L

    @Test fun separatorTidakMemisahTanyaJawabRunLanjut() {
        assertFalse(ChatLayoutCore.shouldShowTimeSeparator("user", "assistant", 0L + hour, 7 * hour))
    }
    @Test fun separatorMunculUntukPesanBaruSetelahJeda() {
        assertTrue(ChatLayoutCore.shouldShowTimeSeparator("assistant", "user", hour, 7 * hour))
        assertTrue(ChatLayoutCore.shouldShowTimeSeparator("assistant", "assistant", hour, 7 * hour))
    }
    @Test fun separatorTidakMunculJedaPendek() {
        assertFalse(ChatLayoutCore.shouldShowTimeSeparator("assistant", "user", hour, hour + 60_000L))
    }
    @Test fun aksiSembunyiSaatStreamingPesanTerakhir() {
        assertFalse(ChatLayoutCore.actionsVisible(true, "assistant", true))
        assertTrue(ChatLayoutCore.actionsVisible(true, "assistant", false))
        assertTrue(ChatLayoutCore.actionsVisible(false, "assistant", true))
        assertTrue(ChatLayoutCore.actionsVisible(true, "user", false))
    }
}
