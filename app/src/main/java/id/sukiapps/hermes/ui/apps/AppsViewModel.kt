package id.sukiapps.hermes.ui.apps

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import id.sukiapps.hermes.ApkShareProvider
import id.sukiapps.hermes.data.local.ArtifactEntity
import id.sukiapps.hermes.data.local.ArtifactRepository
import id.sukiapps.hermes.util.FileUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * v10 — ViewModel tab Apps (Artefak & Media). File disimpan di
 * filesDir/artifacts/; Buka/Bagikan memakai ApkShareProvider (jalur "doc"),
 * Unduh menyalin ke folder Unduhan via MediaStore (tanpa permission).
 */
@HiltViewModel
class AppsViewModel @Inject constructor(
    private val repo: ArtifactRepository,
    @ApplicationContext private val ctx: Context
) : ViewModel() {

    init {
        // Code89: indeks file fisik lama agar tidak kosong palsu.
        viewModelScope.launch(Dispatchers.IO) { repo.scanUnindexed(ctx) }
    }

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val snackbar: SharedFlow<String> = _snackbar

    /** tab: "artefak" | "media". */
    fun itemsFor(tab: String): Flow<List<ArtifactEntity>> = repo.artifacts(tab)

    /** Salin file dari URI picker ke filesDir/artifacts/ (nama unik). */
    fun addFile(uri: Uri) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val info = FileUtil.info(ctx, uri)
                    val dir = File(ctx.filesDir, "artifacts").apply { mkdirs() }
                    val dest = uniqueFile(dir, info.name.ifBlank { "file" })
                    val copied = ctx.contentResolver.openInputStream(uri)?.use { ins ->
                        dest.outputStream().use { out -> ins.copyTo(out) }
                        true
                    } ?: false
                    if (!copied) return@withContext "Gagal membaca file"
                    val mime = ctx.contentResolver.getType(uri)
                    val type = if (mime != null &&
                        (mime.startsWith("image/") || mime.startsWith("video/") || mime.startsWith("audio/"))
                    ) "media" else "artefak"
                    val id = repo.addArtifact(dest.name, type, dest.absolutePath, dest.length())
                    if (id < 0) {
                        dest.delete()
                        "Gagal menyimpan"
                    } else {
                        "Ditambahkan ke ${if (type == "media") "Media" else "Artefak"}"
                    }
                } catch (e: Exception) {
                    "Gagal: ${e.message}"
                }
            }
            _snackbar.emit(msg)
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            _snackbar.emit(if (repo.deleteArtifact(id)) "File dihapus" else "Gagal menghapus")
        }
    }

    /** Buka dengan aplikasi yang cocok (via provider, grant baca per-intent). */
    fun open(a: ArtifactEntity) {
        val f = File(a.path)
        if (!f.isFile()) {
            note("File tidak ditemukan")
            return
        }
        try {
            val uri = ApkShareProvider.docUriFor(ctx, f)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mimeOf(f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            note("Tidak ada aplikasi pembuka file ini")
        } catch (e: Exception) {
            note("Gagal membuka file")
        }
    }

    /** Bagikan via chooser sistem (via provider, grant baca per-intent). */
    fun share(a: ArtifactEntity) {
        val f = File(a.path)
        if (!f.isFile()) {
            note("File tidak ditemukan")
            return
        }
        try {
            val uri = ApkShareProvider.docUriFor(ctx, f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mimeOf(f)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "Bagikan file")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
        } catch (e: Exception) {
            note("Gagal membagikan")
        }
    }

    /** Salin ke folder Unduhan via MediaStore (API 29+, tanpa permission). */
    fun download(a: ArtifactEntity) {
        viewModelScope.launch {
            val msg = withContext(Dispatchers.IO) {
                try {
                    val f = File(a.path)
                    if (!f.isFile()) return@withContext "File tidak ditemukan"
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, a.name)
                        put(MediaStore.Downloads.MIME_TYPE, mimeOf(f))
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val coll = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    val dst = ctx.contentResolver.insert(coll, values)
                        ?: return@withContext "Gagal mengunduh"
                    val written = ctx.contentResolver.openOutputStream(dst)?.use { out ->
                        f.inputStream().use { ins -> ins.copyTo(out) }
                        true
                    } ?: false
                    if (!written) return@withContext "Gagal mengunduh"
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    ctx.contentResolver.update(dst, values, null, null)
                    "Diunduh ke folder Unduhan"
                } catch (e: Exception) {
                    "Gagal mengunduh"
                }
            }
            _snackbar.emit(msg)
        }
    }

    private fun note(msg: String) {
        viewModelScope.launch { _snackbar.emit(msg) }
    }

    private fun mimeOf(f: File): String {
        val ext = f.name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 1
        while (f.exists()) {
            f = File(dir, "$base-$n$ext")
            n++
        }
        return f
    }
}
