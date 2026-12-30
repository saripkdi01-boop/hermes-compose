package id.sukiapps.hermes.ui.adaptive

/** Kelas lebar jendela ala WindowSizeClass (dp). */
enum class WidthClass { COMPACT, MEDIUM, EXPANDED }

object Adaptive {
    fun widthClass(widthDp: Int): WidthClass = when {
        widthDp < 600 -> WidthClass.COMPACT
        widthDp < 840 -> WidthClass.MEDIUM
        else -> WidthClass.EXPANDED
    }

    /** Dua panel daftar+chat hanya expanded (tablet/foldable terbuka). */
    fun twoPane(widthDp: Int): Boolean = widthClass(widthDp) == WidthClass.EXPANDED

    /** Lebar maks bubble user proporsional per kelas. */
    fun userBubbleMaxDp(widthDp: Int): Int = when (widthClass(widthDp)) {
        WidthClass.COMPACT -> (widthDp - 56).coerceIn(240, 304)
        WidthClass.MEDIUM -> 440
        WidthClass.EXPANDED -> 560
    }

    /** Ruang kanan bubble assistant agar tidak full-bleed di layar lebar. */
    fun assistantEndPaddingDp(widthDp: Int): Int = when (widthClass(widthDp)) {
        WidthClass.COMPACT -> 28
        WidthClass.MEDIUM -> 96
        WidthClass.EXPANDED -> 180
    }

    fun sidePanelWidthDp(widthDp: Int): Int =
        if (twoPane(widthDp)) 320 else 0
}
