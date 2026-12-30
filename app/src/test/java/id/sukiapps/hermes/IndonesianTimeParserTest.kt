package id.sukiapps.hermes

import id.sukiapps.hermes.util.IndonesianTimeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Unit test JVM untuk IndonesianTimeParser (tab Pengingat, Layar Agen). */
class IndonesianTimeParserTest {

    private val now = LocalDateTime.of(2026, 10, 16, 10, 0) // Jumat 10:00

    @Test
    fun parse_besokJam9_ambiguous() {
        val r = IndonesianTimeParser.parse("besok jam 9", now)
        assertEquals(2, r.size)
        assertEquals("2026-10-17", r[0].toDateString())
        assertEquals("09:00", r[0].toTimeString())
        assertEquals("21:00", r[1].toTimeString())
    }

    @Test
    fun parse_besokJam9Pagi_single() {
        val r = IndonesianTimeParser.parse("besok jam 9 pagi", now)
        assertEquals(1, r.size)
        assertEquals("2026-10-17", r[0].toDateString())
        assertEquals("09:00", r[0].toTimeString())
    }

    @Test
    fun parse_jam5Sore_rollBesokBilaLewat() {
        val pagi = IndonesianTimeParser.parse("jam 5 sore", now)
        assertEquals(1, pagi.size)
        assertEquals("2026-10-16", pagi[0].toDateString())
        assertEquals("17:00", pagi[0].toTimeString())

        val malam = IndonesianTimeParser.parse(
            "jam 5 sore", LocalDateTime.of(2026, 10, 16, 18, 0)
        )
        assertEquals("2026-10-17", malam[0].toDateString())
    }

    @Test
    fun parse_jam9TanpaPenanda_ambiguous() {
        val r = IndonesianTimeParser.parse("jam 9", now)
        assertEquals(2, r.size)
        assertEquals("09:00", r[0].toTimeString())
        assertEquals("21:00", r[1].toTimeString())
    }

    @Test
    fun parse_nantiMalamJam8() {
        val r = IndonesianTimeParser.parse("nanti malam jam 8", now)
        assertEquals(1, r.size)
        assertEquals("20:00", r[0].toTimeString())
        assertEquals("2026-10-16", r[0].toDateString())
    }

    @Test
    fun parse_dalam2Jam() {
        val r = IndonesianTimeParser.parse("dalam 2 jam", now)
        assertEquals(1, r.size)
        assertEquals("2026-10-16", r[0].toDateString())
        assertEquals("12:00", r[0].toTimeString())
    }

    @Test
    fun parse_dalam30Menit() {
        val r = IndonesianTimeParser.parse("ingatkan dalam 30 menit", now)
        assertEquals(1, r.size)
        assertEquals("10:30", r[0].toTimeString())
    }

    @Test
    fun parse_seninDepan() {
        // Jumat 16 Okt → Senin depan = 26 Okt 2026.
        val r = IndonesianTimeParser.parse("senin depan jam 10 pagi", now)
        assertEquals(1, r.size)
        assertEquals("2026-10-26", r[0].toDateString())
        assertEquals("10:00", r[0].toTimeString())
    }

    @Test
    fun parse_hariSenin() {
        // Jumat 16 Okt → Senin terdekat = 19 Okt 2026.
        val r = IndonesianTimeParser.parse("hari senin jam 8", now)
        assertEquals(2, r.size) // "jam 8" ambigu
        assertEquals("2026-10-19", r[0].toDateString())
    }

    @Test
    fun parse_tanggal20Jam10() {
        val r = IndonesianTimeParser.parse("tanggal 20 jam 10", now)
        assertEquals(2, r.size)
        assertEquals("2026-10-20", r[0].toDateString())
        assertEquals("10:00", r[0].toTimeString())
        assertEquals("22:00", r[1].toTimeString())
    }

    @Test
    fun parse_tanggalLewat_bulanDepan() {
        val r = IndonesianTimeParser.parse("tanggal 5 jam 9 pagi", now)
        assertEquals("2026-11-05", r[0].toDateString())
    }

    @Test
    fun parse_lusa() {
        val r = IndonesianTimeParser.parse("lusa jam 7 pagi", now)
        assertEquals("2026-10-18", r[0].toDateString())
        assertEquals("07:00", r[0].toTimeString())
    }

    @Test
    fun parse_pagiIniJamX() {
        val r = IndonesianTimeParser.parse("pagi ini jam 8", now)
        assertEquals(1, r.size)
        assertEquals("08:00", r[0].toTimeString())
    }

    @Test
    fun parse_jam12Malam() {
        val r = IndonesianTimeParser.parse("jam 12 malam", now)
        assertEquals(1, r.size)
        assertEquals("00:00", r[0].toTimeString())
    }

    @Test
    fun parse_tidakDikenali_kosong() {
        assertTrue(IndonesianTimeParser.parse("halo apa kabar", now).isEmpty())
        assertTrue(IndonesianTimeParser.parse("", now).isEmpty())
    }
}
