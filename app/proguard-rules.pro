# Hermes Chat — Proguard rules.
# minifyEnabled=false saat ini, file ini disiapkan untuk build release mendatang.
-keep class id.sukiapps.hermes.data.local.** { *; }
-keep class id.sukiapps.hermes.data.remote.** { *; }
-keepclasseswithmembernames class * {
    @androidx.room.* <methods>;
}
# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *; }
# Rhino JS inline (code71): java.beans tidak ada di Android, jalur itu tidak dipakai.
-dontwarn java.beans.**
# JNI Rust hermes-core: nama kelas/metode native tidak boleh di-rename R8.
-keep class id.sukiapps.hermes.domain.core.HermesCoreNative { *; }
