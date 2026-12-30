package id.sukiapps.hermes.domain.chat

/** v8 — logika murni aksi pesan + composer premium (uji unit). */
object MessageActionsCore {
    val REACTIONS = listOf("❤️", "👍", "😂", "😮", "😢", "🙏", "🔥")

    /** Ketuk emoji sama = lepas reaksi; beda = ganti. */
    fun toggleReaction(current: String?, picked: String): String? =
        if (current == picked) null else picked

    fun canDelete(role: String): Boolean = role == "user"

    fun excerpt(content: String, max: Int = 120): String {
        val clean = content.trim().replace(Regex("\\s+"), " ")
        return if (clean.length <= max) clean
        else clean.substring(0, max) + "…"
    }

    fun forwardLabel(role: String): String =
        if (role == "user") "Diteruskan dari Anda" else "Diteruskan dari Hermes"

    fun replyPrompt(senderName: String, excerpt: String, text: String): String =
        "[Membalas $senderName: \"$excerpt\"]\n$text"
}

object ComposerCore {
    enum class RecordState { IDLE, RECORDING, STOPPED }

    fun nextOnMic(state: RecordState): RecordState = when (state) {
        RecordState.IDLE -> RecordState.RECORDING
        RecordState.RECORDING -> RecordState.STOPPED
        RecordState.STOPPED -> RecordState.RECORDING
    }

    fun formatTimer(seconds: Long): String {
        val s = seconds.coerceAtLeast(0)
        return "%d:%02d".format(s / 60, s % 60)
    }

    enum class AttachKind { IMAGE, VIDEO, AUDIO, TEXT, FILE }

    fun kindOf(mime: String?, name: String): AttachKind {
        val lower = name.lowercase()
        return when {
            mime?.startsWith("image/") == true -> AttachKind.IMAGE
            mime?.startsWith("video/") == true ||
                lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
                lower.endsWith(".mov") || lower.endsWith(".webm") ->
                AttachKind.VIDEO
            mime?.startsWith("audio/") == true ||
                lower.endsWith(".m4a") || lower.endsWith(".mp3") ||
                lower.endsWith(".ogg") || lower.endsWith(".wav") ->
                AttachKind.AUDIO
            mime?.startsWith("text/") == true ||
                lower.endsWith(".txt") || lower.endsWith(".md") ||
                lower.endsWith(".json") || lower.endsWith(".csv") ->
                AttachKind.TEXT
            else -> AttachKind.FILE
        }
    }

    /** Tinggi bar waveform deterministik dari amplitudo 0..32767. */
    fun waveHeight(amplitude: Int, index: Int): Float {
        val base = (amplitude.coerceIn(0, 32767) / 32767f)
        val wobble = ((index * 37) % 10) / 10f * 0.35f
        return (0.15f + base * 0.7f + wobble).coerceIn(0.12f, 1f)
    }
}
