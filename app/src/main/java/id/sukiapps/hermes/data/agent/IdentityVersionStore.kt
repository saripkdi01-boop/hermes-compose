package id.sukiapps.hermes.data.agent

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.data.local.AppDao
import id.sukiapps.hermes.data.local.IdentityMetaEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * v10 — Versioning file jiwa (soul.md, memory.md, agents.md, todo.md).
 *
 * Alur: SETIAP kali file jiwa disimpan, panggil [backupBeforeWrite] DULU —
 * salinan versi lama disimpan ke filesDir/backup/identity/<nama>.<waktu>.md
 * (maksimal 3 versi per file; yang terlama dihapus). Setelah tulis berhasil,
 * panggil [recordEdit] untuk mencatat tanggal edit ke tabel identity_meta.
 *
 * Hook dipasang di AgentViewModel.saveOne/saveAll (satu-satunya penulis
 * file jiwa) — bukan di AgentFiles.write agar seeding awal tidak ikut
 * ter-versioning.
 */
@Singleton
class IdentityVersionStore @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val dao: AppDao
) {
    companion object {
        private const val MAX_VERSIONS = 3
    }

    private fun backupDir(): File =
        File(ctx.filesDir, "backup/identity").apply { mkdirs() }

    /**
     * Salin versi SAAT INI ke backup (panggil sebelum menimpa file).
     * Mengembalikan file backup bila berhasil, null bila file belum ada.
     */
    suspend fun backupBeforeWrite(name: String): File? = withContext(Dispatchers.IO) {
        try {
            val src = File(AgentFiles.dir(ctx), name)
            if (!src.exists()) return@withContext null
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
            val dst = File(backupDir(), "$name.$stamp.md")
            src.copyTo(dst, overwrite = true)
            prune(name)
            dst
        } catch (e: Exception) {
            null
        }
    }

    /** Catat tanggal edit file jiwa ke identity_meta. */
    suspend fun recordEdit(name: String) = withContext(Dispatchers.IO) {
        try {
            dao.upsertIdentityMeta(
                IdentityMetaEntity(file = name, editedAt = System.currentTimeMillis())
            )
        } catch (e: Exception) {
            // Best-effort.
        }
    }

    /** Daftar versi backup (terbaru dulu, maks 3). */
    suspend fun versions(name: String): List<File> = withContext(Dispatchers.IO) {
        try {
            backupDir().listFiles { f -> f.name.startsWith("$name.") }
                ?.sortedByDescending { it.name }
                ?.take(MAX_VERSIONS)
                .orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Kembalikan file jiwa ke versi backup (dengan konfirmasi di UI). */
    suspend fun restore(name: String, backup: File): Boolean =
        withContext(Dispatchers.IO) {
            try {
                if (!backup.exists()) return@withContext false
                backupBeforeWrite(name) // amankan versi saat ini dulu
                backup.copyTo(File(AgentFiles.dir(ctx), name), overwrite = true)
                recordEdit(name)
                true
            } catch (e: Exception) {
                false
            }
        }

    suspend fun editedAt(name: String): Long? = withContext(Dispatchers.IO) {
        try {
            dao.identityMeta(name)?.editedAt
        } catch (e: Exception) {
            null
        }
    }

    private fun prune(name: String) {
        val all = backupDir().listFiles { f -> f.name.startsWith("$name.") }
            ?.sortedByDescending { it.name }
            .orEmpty()
        all.drop(MAX_VERSIONS).forEach { runCatching { it.delete() } }
    }
}
