package id.sukiapps.hermes.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Hasil parse satu kandidat waktu.
 */
data class ParsedTime(
    val date: LocalDate,
    val time: LocalTime,
    val label: String
) {
    fun toDateString(): String = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
    fun toTimeString(): String = time.format(DateTimeFormatter.ofPattern("HH:mm"))
}

/**
 * v10 — Parser waktu Bahasa Indonesia untuk input natural pengingat.
 *
 * Mengembalikan 0..2 kandidat:
 * - 0 = tidak dikenali,
 * - 1 = yakin (satu makna),
 * - 2 = ambigu → UI menampilkan 2 kandidat untuk dipilih user.
 *
 * Didukung (case-insensitive):
 * - "besok jam 9" / "besok jam 9 pagi"
 * - "lusa"
 * - "nanti malam jam 8" / "nanti malam" (→ 20:00)
 * - "jam 5 sore" (→ 17:00; bila sudah lewat → besok)
 * - "jam 9" tanpa penanda → ambigu: [09:00, 21:00]
 * - "dalam 2 jam" / "dalam 30 menit"
 * - "senin depan" / "hari senin" (Senin–Minggu)
 * - "tanggal 20 jam 10"
 * - "pagi/siang/sore/malam ini jam X"
 *
 * Tanpa library tambahan — java.time saja (minSdk 30).
 */
object IndonesianTimeParser {

    private val ID = Locale("id", "ID")
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

    private val DAY_NUM = mapOf(
        "senin" to 1, "selasa" to 2, "rabu" to 3, "kamis" to 4,
        "jumat" to 5, "sabtu" to 6, "minggu" to 7
    )

    private val DALAM_RE = Regex("""dalam\s+(\d+)\s*(jam|menit)""")
    private val JAM_RE =
        Regex("""(?:jam|pukul)\s+(\d{1,2})(?:[:.](\d{2}))?\s*(pagi|siang|sore|malam)?""")
    private val TANGGAL_RE = Regex("""tanggal\s+(\d{1,2})""")
    private val MARK_RE = Regex("""\b(pagi|siang|sore|malam)\b""")

    fun parse(input: String, now: LocalDateTime = LocalDateTime.now()): List<ParsedTime> {
        val s = input.trim().lowercase(ID)
        if (s.isEmpty()) return emptyList()
        val today = now.toLocalDate()

        // 1) "dalam N jam/menit" — paling spesifik, cek dulu.
        DALAM_RE.find(s)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return@let
            if (n <= 0) return@let
            val unit = m.groupValues[2]
            val dt = if (unit == "jam") now.plusHours(n.toLong())
            else now.plusMinutes(n.toLong())
            val t = dt.toLocalTime().withSecond(0).withNano(0)
            return listOf(
                ParsedTime(
                    dt.toLocalDate(), t,
                    "Dalam $n $unit, ${t.format(TIME_FMT)}"
                )
            )
        }

        // 2) Jangkar hari.
        var dayOffset = 0
        var dayName: String? = null
        var monthDay: Int? = null
        var nextWeek = false
        when {
            s.contains("lusa") -> dayOffset = 2
            s.contains("besok") -> dayOffset = 1
        }
        for (name in DAY_NUM.keys) {
            if (Regex("""\b$name\b""").containsMatchIn(s)) {
                dayName = name
                break
            }
        }
        TANGGAL_RE.find(s)?.let { monthDay = it.groupValues[1].toIntOrNull() }
        if (dayName != null && s.contains("depan")) nextWeek = true

        val anchored = dayName != null || monthDay != null || dayOffset > 0
        val date: LocalDate = when {
            monthDay != null -> {
                var d = today.withDayOfMonth(
                    monthDay!!.coerceAtMost(today.lengthOfMonth())
                )
                if (d.isBefore(today)) {
                    val nm = today.plusMonths(1)
                    d = nm.withDayOfMonth(
                        monthDay!!.coerceAtMost(nm.lengthOfMonth())
                    )
                }
                d
            }

            dayName != null -> {
                val want = DAY_NUM[dayName]!!
                var add = (want - today.dayOfWeek.value + 7) % 7
                // "senin depan" SELALU minggu berikutnya; "hari senin"
                // yang jatuh hari ini dianggap minggu depan (tegas, jujur).
                if (add == 0 || nextWeek) add += 7
                today.plusDays(add.toLong())
            }

            else -> today.plusDays(dayOffset.toLong())
        }

        // 3) Waktu eksplisit: "jam H[:MM] [penanda]".
        JAM_RE.find(s)?.let { jm ->
            val h = jm.groupValues[1].toIntOrNull() ?: return@let
            val min = jm.groupValues[2].takeIf { it.isNotEmpty() }
                ?.toIntOrNull() ?: 0
            if (h !in 0..23 || min !in 0..59) return@let
            // Penanda bisa sesudah jam ("jam 8 malam") ATAU di tempat lain
            // ("nanti malam jam 8", "pagi ini jam 8"). Untuk jam >= 13
            // (sudah 24-jam) penanda diabaikan.
            val mark = jm.groupValues[3].takeIf { it.isNotEmpty() }
                ?: if (h < 13) MARK_RE.find(s)?.groupValues?.get(1) else null
            return if (mark == null && h < 13) {
                // Ambigu: pagi ATAU malam → 2 kandidat untuk dipilih.
                listOf(
                    roll(ParsedTime(date, LocalTime.of(h, min), ""), now, anchored),
                    roll(
                        ParsedTime(date, LocalTime.of((h + 12) % 24, min), ""),
                        now, anchored
                    )
                ).map { withLabel(it, today) }
            } else {
                val hour = if (mark == null) h else resolveHour(h, mark)
                listOf(
                    withLabel(
                        roll(
                            ParsedTime(date, LocalTime.of(hour, min), ""),
                            now, anchored
                        ),
                        today
                    )
                )
            }
        }

        // 4) "nanti malam" tanpa jam → 20:00.
        if (s.contains("nanti malam")) {
            return listOf(
                withLabel(
                    roll(ParsedTime(date, LocalTime.of(20, 0), ""), now, anchored),
                    today
                )
            )
        }

        return emptyList()
    }

    /** Waktu yang sudah lewat (tanpa jangkar hari eksplisit) → geser besok. */
    private fun roll(p: ParsedTime, now: LocalDateTime, anchored: Boolean): ParsedTime {
        if (anchored) return p
        val dt = LocalDateTime.of(p.date, p.time)
        return if (!dt.isAfter(now)) p.copy(date = p.date.plusDays(1)) else p
    }

    private fun withLabel(p: ParsedTime, today: LocalDate): ParsedTime {
        val day = when {
            p.date == today -> "Hari ini"
            p.date == today.plusDays(1) -> "Besok"
            p.date == today.plusDays(2) -> "Lusa"
            else -> p.date.format(DateTimeFormatter.ofPattern("d MMM yyyy", ID))
        }
        return p.copy(label = "$day, ${p.time.format(TIME_FMT)}")
    }

    private fun resolveHour(h: Int, mark: String): Int = when (mark) {
        "pagi" -> h % 12
        "siang", "sore" -> if (h == 12) 12 else (h + 12) % 24
        "malam" -> if (h == 12) 0 else (h + 12) % 24
        else -> h
    }
}
