package id.sukiapps.hermes.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Code89 migrasi tes88 -> 89 (dev/user): ekspor/impor file terenkripsi
 * AES-GCM + PBKDF2 passphrase user. Isi: folder agent/ + hermes-runtime/
 * (antrean, jaringan agent, jiwa, memori). Secret TIDAK ikut: file
 * bernama mengandung key/token/secret/password/credential dilewati,
 * API key tetap di Keystore masing-masing aplikasi.
 * Impor selalu membuat snapshot rollback dulu; tidak menghapus data.
 */
object Migration89 {
    private const val MAGIC = "HERMES89MIG1"
    private val secretName = Regex(
        "(?i)(api[_-]?key|token|secret|password|credential|keystore)")
    val INCLUDE_DIRS = listOf("agent", "hermes-runtime")

    fun isSecretFile(name: String): Boolean = secretName.containsMatchIn(name)

    private fun key(pass: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(pass.toCharArray(), salt, 120_000, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun zipDirs(base: File): Pair<ByteArray, Int> {
        val bos = ByteArrayOutputStream(); var count = 0
        ZipOutputStream(bos).use { zip ->
            INCLUDE_DIRS.forEach { d ->
                val dir = File(base, d)
                if (!dir.isDirectory) return@forEach
                dir.walkTopDown().filter { it.isFile }
                    .filter { !isSecretFile(it.name) }
                    .filter { it.length() < 20_000_000 }
                    .forEach { f ->
                        zip.putNextEntry(ZipEntry(
                            f.relativeTo(base).path))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry(); count++
                    }
            }
        }
        return bos.toByteArray() to count
    }

    fun exportEncrypted(base: File, passphrase: String): Pair<ByteArray, Int> {
        require(passphrase.length >= 8) { "Passphrase minimal 8 karakter." }
        val (zip, count) = zipDirs(base)
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt),
            GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(zip)
        val out = ByteArrayOutputStream()
        out.write(MAGIC.toByteArray()); out.write(salt); out.write(iv)
        out.write(ct)
        return out.toByteArray() to count
    }

    /** Impor + snapshot rollback otomatis. Return (file, pathRollback). */
    fun importEncrypted(
        base: File, payload: ByteArray, passphrase: String
    ): Pair<Int, File> {
        // Tes88 belum punya ekspor terenkripsi: terima juga ZIP polos
        // berisi agent/ + hermes-runtime/ (backup manual), tetap
        // snapshot rollback + guard zip-slip/secret.
        if (payload.size >= 2 && payload[0] == 'P'.code.toByte() &&
            payload[1] == 'K'.code.toByte()) {
            val (snapshot, _) = zipDirs(base)
            val rollback = File(base,
                "migration-rollback-${System.currentTimeMillis()}.zip")
            rollback.writeBytes(snapshot)
            return extractZip(base, payload) to rollback
        }
        require(payload.size > MAGIC.length + 28) { "File migrasi tidak valid." }
        require(String(payload.copyOfRange(0, MAGIC.length)) == MAGIC) {
            "Bukan file migrasi Hermes code89." }
        val salt = payload.copyOfRange(MAGIC.length, MAGIC.length + 16)
        val iv = payload.copyOfRange(MAGIC.length + 16, MAGIC.length + 28)
        val ct = payload.copyOfRange(MAGIC.length + 28, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt),
            GCMParameterSpec(128, iv))
        val zip = cipher.doFinal(ct) // passphrase salah -> exception
        val (snapshot, _) = zipDirs(base)
        val rollback = File(base,
            "migration-rollback-${System.currentTimeMillis()}.zip")
        rollback.writeBytes(snapshot)
        return extractZip(base, zip) to rollback
    }

    fun extractZip(base: File, zip: ByteArray): Int {
        var count = 0
        val baseCanon = base.canonicalFile
        ZipInputStream(ByteArrayInputStream(zip)).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val target = File(base, e.name).canonicalFile
                require(target.path.startsWith(baseCanon.path)) {
                    "Entri zip berbahaya: ${e.name}" }
                require(INCLUDE_DIRS.any {
                    e.name == it || e.name.startsWith("$it/") }) {
                    "Entri di luar folder migrasi: ${e.name}" }
                if (!e.isDirectory && !isSecretFile(target.name)) {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zin.copyTo(it) }
                    count++
                }
                e = zin.nextEntry
            }
        }
        return count
    }

    fun latestRollback(base: File): File? = base.listFiles()
        ?.filter { it.name.startsWith("migration-rollback-") }
        ?.maxByOrNull { it.lastModified() }

    fun restoreRollback(base: File): Int {
        val rb = latestRollback(base)
            ?: error("Belum ada snapshot rollback.")
        return extractZip(base, rb.readBytes())
    }
}
