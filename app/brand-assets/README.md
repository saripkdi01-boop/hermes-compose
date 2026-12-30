# Brand assets (base64)

Ikon launcher dan splash Hermes Agent by SukiApps disimpan sebagai teks
base64 (`*.png.b64`) agar snapshot repo teks dapat membawanya tanpa file
biner. Task Gradle `decodeBrandAssets` di `app/build.gradle.kts`
mendecode-nya persis byte asli ke `build/generated/brandRes/` sebelum
resource diproses. Jangan edit manual; regenerate dari PNG asli.
