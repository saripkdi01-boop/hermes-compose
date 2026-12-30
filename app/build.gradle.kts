plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.chaquopy)
}

android {
    namespace = "id.sukiapps.hermes"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.sukiapps.hermes"
        minSdk = 27
        targetSdk = 34
        versionCode = 66
        versionName = "20.2" // v20.2: audit v20 (toolkit agen v20.1 + gaya Muse) — kartu izin menampilkan isi lengkap & dapat digulir, timeout execute_code ditegakkan di Python, CronJobStore aman-konkuren & toleran entri rusak, PlanValidator/AppCapabilities mengenali tool v20.1, deskripsi skill satu baris. v20.1: toolkit agen ala Hermes Agent desktop — todo, session_search, skills, execute_code (Python on-device), cronjob, delegate_task. v20.0: gaya visual Muse — palet netral near-black (default) + gaya Hangat, semua peran warna M3 terisi, top bar minimal, sheet alat "+", riwayat per waktu. v19.4: ikon adaptive + themed (monochrome), kebersihan repo (.bak/zip/kode mati dihapus), build-gate menjalankan test + lint. v19.3: Jiwa ala asisten pribadi — prompt berprioritas (ingatan & todo dipertahankan), konteks waktu, saran proaktif dari todo, sapaan sesuai jam, bacakan jawaban otomatis. v19.2: UI modern — edge-to-edge + insets benar, emoji picker + reaksi di chat utama, Pengaturan ringkas (Selengkapnya), tap target 48dp. v19.1: audit stabilitas & keamanan (Stop memutus HTTP, restore backup tanpa crash, API key terkunci ke host provider, Termux eksplisit, regenerate tanpa duplikat). v19: target share sheet (ACTION_SEND → draf chat baru) + mode chat incognito (skema Room v6, kolom incognito; tidak masuk riwayat/ingatan, terhapus saat pindah chat)

        // D1 (14.30): Chaquopy butuh ABI native Python. arm64-v8a = semua HP
        // target (A76 dkk); x86_64 = emulator. Tiap ABI menambah MB APK —
        // delta diukur dari artifact CI dan dilaporkan di deskripsi PR.
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        release {
            // CI menghasilkan APK unsigned; signing dilakukan maintainer
            // dengan keystore resmi sebelum didistribusikan.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// D1 (14.30): Chaquopy 17.1.0 — AGP proyek 8.7.3 ada dalam rentang dukungannya
// (7.3–9.4) dan minSdk 30 ≥ 24; runtime Python tetap 3.11. Alasan naik dari
// 16.0.0: 16.0 memakai org.gradle.util.VersionNumber di checkAgpVersion, kelas
// yang dihapus di Gradle 9 → build-gate (Gradle 9.8.1) merah; 17.1 tidak lagi
// memakainya dan menangani Gradle 9 secara eksplisit.
//
// pyc.src = false: Chaquopy 17.x mewajibkan buildPython se-major.minor dengan
// Python aplikasi (3.11), sementara workflow CI tidak menyiapkan Python 3.11.
// Tanpa pip/staticProxy, satu-satunya pemakai buildPython adalah kompilasi pyc
// sumber — mematikannya melepas ketergantungan build dari buildPython tanpa
// mengubah perilaku D1 (runtime tetap 3.11, toolrunner.py dikirim sebagai .py).
chaquopy {
    defaultConfig {
        version = "3.11"
        pyc {
            src = false
        }
    }
}

dependencies {
    // AndroidX core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.9.0")

    // Compose (versi dikelola BOM)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.navigation.compose)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Network
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // Unit test JVM
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    // v19.1: SQLite asli untuk unit test migrasi Room di JVM (test-only,
    // tidak masuk APK).
    testImplementation(libs.sqlite.jdbc)
}
