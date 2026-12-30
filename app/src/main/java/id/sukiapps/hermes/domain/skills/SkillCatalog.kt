package id.sukiapps.hermes.domain.skills

/**
 * Skills on-demand (Fase 1, 30 Des 2026) — progressive disclosure
 * ala SKILL.md: katalog hanya memuat nama+deskripsi (murah token);
 * isi skill dimuat HANYA bila relevan DAN disetujui user.
 * Murni Kotlin; sumber file lokal tanggung jawab lapisan data.
 */
data class SkillMeta(val name: String, val description: String)

data class SkillDocument(val meta: SkillMeta, val body: String)

object SkillCatalog {

    const val MAX_BODY_CHARS = 12_000

    /** Parse frontmatter sederhana: --- name: x / description: y --- */
    fun parse(markdown: String): SkillDocument? {
        val lines = markdown.lines()
        if (lines.firstOrNull()?.trim() != "---") return null
        var name = ""
        var description = ""
        var i = 1
        while (i < lines.size && lines[i].trim() != "---") {
            val line = lines[i]
            when {
                line.startsWith("name:") ->
                    name = line.removePrefix("name:").trim().trim('"')
                line.startsWith("description:") ->
                    description = line.removePrefix("description:").trim().trim('"')
            }
            i++
        }
        if (i >= lines.size || name.isBlank()) return null
        if (!Regex("^[a-z][a-z0-9_-]{1,63}$").matches(name)) return null
        val body = lines.drop(i + 1).joinToString("\n").trim()
        return SkillDocument(
            SkillMeta(name, description.take(300)),
            body.take(MAX_BODY_CHARS)
        )
    }

    /** Blok katalog hemat token untuk system prompt. */
    fun catalogBlock(metas: List<SkillMeta>): String {
        if (metas.isEmpty()) return ""
        return buildString {
            append("Skill tersedia (minta izin user sebelum memuat isinya):")
            for (m in metas.take(30)) {
                append("\n- ${m.name}: ${m.description}")
            }
        }
    }

    /** Skill yang relevan dengan prompt (kata kunci nama/deskripsi). */
    fun relevant(metas: List<SkillMeta>, prompt: String): List<SkillMeta> {
        val words = prompt.lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 4 }.toSet()
        return metas.filter { meta ->
            val hay = (meta.name + " " + meta.description).lowercase()
            words.any { hay.contains(it) }
        }
    }

    /**
     * Muat isi skill hanya dengan persetujuan eksplisit user.
     * Tanpa persetujuan → null, bukan diam-diam dimuat.
     */
    fun loadApproved(doc: SkillDocument, userApproved: Boolean): String? =
        if (!userApproved) null
        else "[Skill: ${doc.meta.name}]\n${doc.body}"
}
