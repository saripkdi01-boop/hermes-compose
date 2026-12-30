package id.sukiapps.hermes.data.local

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

    suspend fun get(id: Long): ArtifactEntity? {
        return try {
            dao.artifactById(id)
        } catch (e: Exception) {
            null
        }
    }
}
