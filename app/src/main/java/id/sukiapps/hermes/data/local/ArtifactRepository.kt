package id.sukiapps.hermes.data.local

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.Flow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Repository Apps (Artefak & Media). File disimpan di
 * filesDir/artifacts/; metadata di tabel artifacts.
 */
@Singleton
class ArtifactRepository @Inject constructor(
    private val dao: AppDao
) {
    /** type: "artefak" | "media" | null (semua). */
    fun artifacts(type: String?): Flow<List<ArtifactEntity>> = dao.artifacts(type)

    suspend fun addArtifact(name: String, type: String, path: String, size: Long): Long {
        val n = name.trim()
        if (n.isEmpty() || path.isBlank()) return -1L
        return try {
            dao.insertArtifact(
                ArtifactEntity(name = n, type = type, path = path, size = size)
            )
        } catch (e: Exception) {
            -1L
        }
    }

    /** Hapus metadata + file fisik (best-effort). */
    suspend fun deleteArtifact(id: Long): Boolean {
        return try {
            val a = dao.artifactById(id)
            dao.deleteArtifact(id)
            a?.let { runCatching { File(it.path).delete() } }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Code89: file masuk chat WAJIB terindeks Artefak/Media.
     *  Salin ke filesDir/artifacts/chat/, dedupe nama+ukuran. */
    suspend fun indexChatFile(
        ctx: Context, uri: Uri, name: String, mime: String?
    ): Long {
        return try {
            val dir = File(ctx.filesDir, "artifacts/chat")
                .apply { mkdirs() }
            val safe = name.ifBlank { "file-chat" }
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
            var dest = File(dir, safe)
            if (dest.exists()) {
                val dot = safe.lastIndexOf('.')
                val base = if (dot > 0) safe.substring(0, dot) else safe
                val ext = if (dot > 0) safe.substring(dot) else ""
                var n = 1
                while (dest.exists()) { dest = File(dir, "$base-$n$ext"); n++ }
            }
            val copied = ctx.contentResolver.openInputStream(uri)
                ?.use { ins -> dest.outputStream().use { ins.copyTo(it) }; true }
                ?: false
            if (!copied) return -1L
            val type = if (mime != null && (mime.startsWith("image/") ||
                mime.startsWith("video/") || mime.startsWith("audio/")))
                "media" else "artefak"
            addArtifact(dest.name, type, dest.absolutePath, dest.length())
        } catch (e: Exception) { -1L }
    }

    /** Code89: scan file fisik yang belum terindeks (hasil kerja lama,
     *  lampiran lama) agar Apps tidak kosong palsu. */
    suspend fun scanUnindexed(ctx: Context): Int {
        var added = 0
        try {
            val known = dao.allArtifactsOnce().map { it.path }.toSet()
            val roots = listOf(
                File(ctx.filesDir, "artifacts"),
                File(ctx.filesDir, "hermes-runtime/artifacts"),
                File(ctx.filesDir, "agent/artifacts"))
            roots.filter { it.isDirectory }.forEach { root ->
                root.walkTopDown().filter { it.isFile }
                    .filter { it.absolutePath !in known }
                    .filter { it.length() > 0 }
                    .forEach { f ->
                        val ext = f.extension.lowercase()
                        val type = if (ext in listOf("jpg","jpeg","png",
                            "gif","webp","mp4","mkv","webm","mp3","wav",
                            "ogg","m4a")) "media" else "artefak"
                        if (addArtifact(f.name, type,
                                f.absolutePath, f.length()) > 0) added++
                    }
            }
        } catch (e: Exception) { /* best-effort */ }
        return added
    }

    suspend fun get(id: Long): ArtifactEntity? {
        return try {
            dao.artifactById(id)
        } catch (e: Exception) {
            null
        }
    }
}
