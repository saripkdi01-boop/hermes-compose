package id.sukiapps.hermes.domain

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import id.sukiapps.hermes.BuildConfig

/** Code89: dua edisi satu codebase. Developer = semua fitur;
 *  end user = paket jadi tanpa upgrade diri/editor mentah/shell
 *  bebas/plugin sembarang/multi-account/Lab/token mentah. */
object Edition {
    val isDeveloper: Boolean get() = BuildConfig.IS_DEVELOPER
    val name: String get() = BuildConfig.EDITION
    val label: String get() = if (isDeveloper) "Developer" else "End User"
}

/** Satu sumber kebenaran versi: PackageManager (APK terpasang) +
 *  meta-data core di manifest. Tidak ada angka versi hardcode UI. */
object VersionRegistry {
    data class Info(
        val packageName: String, val versionName: String,
        val versionCode: Long, val coreVersion: String,
        val edition: String
    ) {
        val display: String get() =
            "Hermes v$versionName (code$versionCode) · core $coreVersion · edisi $edition"
    }
    fun read(ctx: Context): Info {
        val pm = ctx.packageManager
        val pi = if (Build.VERSION.SDK_INT >= 33)
            pm.getPackageInfo(ctx.packageName,
                PackageManager.PackageInfoFlags.of(
                    PackageManager.GET_META_DATA.toLong()))
        else @Suppress("DEPRECATION") pm.getPackageInfo(
            ctx.packageName, PackageManager.GET_META_DATA)
        val meta = pi.applicationInfo?.metaData
        return Info(
            packageName = pi.packageName,
            versionName = pi.versionName ?: BuildConfig.VERSION_NAME,
            versionCode = pi.longVersionCode,
            coreVersion = meta?.getString("hermes.core.version")
                ?: "tidak tercatat",
            edition = meta?.getString("hermes.edition") ?: Edition.name
        )
    }
    /** Untuk unit test / tanpa konteks: dari BuildConfig flavor. */
    fun fromBuildConfig(): Info = Info(
        "id.sukiapps.hermes" + if (Edition.isDeveloper) ".dev" else "",
        BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong(),
        "21.15-code89", Edition.name)
}
