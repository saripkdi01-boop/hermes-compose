plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    id("com.chaquo.python")
}

import java.util.Base64
import java.util.Properties
// Brand PNG disimpan sebagai teks base64 (app/brand-assets/**/*.png.b64)
// agar snapshot repo teks bisa membawanya; task ini decode persis byte
// aslinya ke generated res sebelum resource diproses.
val brandResDir = layout.buildDirectory.dir("generated/brandRes")
val decodeBrandAssets by tasks.registering {
    val src = layout.projectDirectory.dir("brand-assets")
    inputs.dir(src)
    outputs.dir(brandResDir)
    doLast {
        val outRoot = brandResDir.get().asFile
        outRoot.deleteRecursively()
        src.asFile.walkTopDown().filter { it.name.endsWith(".b64") }.forEach { f ->
            val rel = f.relativeTo(src.asFile).path.removeSuffix(".b64")
            val out = outRoot.resolve(rel)
            out.parentFile.mkdirs()
            out.writeBytes(Base64.getMimeDecoder().decode(f.readText()))
        }
    }
}
tasks.named("preBuild") { dependsOn(decodeBrandAssets) }
// Code82 publikasi: lib Rust .so juga teks base64 agar snapshot repo
// membawanya; decode persis ke generated jniLibs sebelum merge native.
val nativeLibsDir = layout.buildDirectory.dir("generated/nativeLibs")
val decodeNativeAssets by tasks.registering {
    val src = layout.projectDirectory.dir("native-assets")
    inputs.dir(src)
    outputs.dir(nativeLibsDir)
    doLast {
        val outRoot = nativeLibsDir.get().asFile
        outRoot.deleteRecursively()
        src.asFile.walkTopDown().filter { it.name.endsWith(".so.b64") }.forEach { f ->
            val rel = f.relativeTo(src.asFile).path.removeSuffix(".b64")
            val out = outRoot.resolve(rel)
            out.parentFile.mkdirs()
            out.writeBytes(Base64.getMimeDecoder().decode(f.readText()))
        }
    }
}
tasks.named("preBuild") { dependsOn(decodeNativeAssets) }

android {
    namespace = "id.sukiapps.hermes"
    sourceSets.getByName("main").res.srcDir(brandResDir)
    sourceSets.getByName("main").jniLibs.srcDir(nativeLibsDir)
    compileSdk = 36
    defaultConfig {
        applicationId = "id.sukiapps.hermes"
        minSdk = 30
        targetSdk = 36
        // Label produk Hermes v8; versionCode harus di atas repo publik
        // main (20.2/code66) agar APK bisa menimpa versi di HP Suki.
        versionCode = 90
        versionName = "21.15"
        manifestPlaceholders["appLabel"] = "Hermes Agent"
        // Chaquopy CPython 3.12: hanya ABI 64-bit.
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    // Split ABI: ML Kit OCR .so per ABI ~7-12 MB; APK universal
    // memuat 4 ABI (~41 MB). Play AAB memisah otomatis; split ini
    // membuat APK sideload arm64 jauh lebih kecil. Universal tetap
    // dibuat untuk emulator x86.
    flavorDimensions += "side"
    productFlavors {
        create("user") {
            dimension = "side"
            versionCode = 90
            versionName = "21.15"
            manifestPlaceholders["appLabel"] = "Hermes Agent"
            manifestPlaceholders["edition"] = "user"
            buildConfigField("boolean", "IS_DEVELOPER", "false")
            buildConfigField("String", "EDITION", "\"user\"")
        }
        create("dev") {
            dimension = "side"
            applicationIdSuffix = ".dev"
            versionCode = 90
            versionName = "21.16-dev"
            manifestPlaceholders["appLabel"] = "Hermes Dev"
            manifestPlaceholders["edition"] = "dev"
            buildConfigField("boolean", "IS_DEVELOPER", "true")
            buildConfigField("String", "EDITION", "\"dev\"")
        }
    }
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }
    signingConfigs {
        getByName("debug") {
            // Keystore debug persisten Hermes di luar repo agar semua
            // build debug berikutnya signature-nya identik dan bisa
            // saling menimpa. Bila file tidak ada (CI/mesin lain),
            // Gradle memakai debug keystore bawaan lingkungan.
            val persistent = file("${rootProject.projectDir}/../hermes-signing/hermes-debug.keystore")
            val propsFile = file("${rootProject.projectDir}/../hermes-signing/signing.properties")
            if (persistent.exists() && propsFile.exists()) {
                val props = Properties()
                propsFile.inputStream().use { props.load(it) }
                storeFile = persistent
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            // CI menghasilkan APK unsigned; signing dilakukan maintainer
            // dengan keystore resmi sebelum didistribusikan.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    buildFeatures { buildConfig = true }
    testOptions {
        unitTests.all {
            it.maxHeapSize = "768m"
            it.maxParallelForks = 1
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
dependencies {
    // Code87: Go service aktif di APK (gomobile AAR, libgojni arm64).
    implementation(files("libs/hermes-go.aar"))
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.dylibso.chicory:runtime:1.3.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // AndroidX core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("org.mozilla:rhino:1.7.15")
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
    // Tor tertanam (Guardian Project, BSD-3) + Terminal Termux (Apache-2.0
    // library; app GPL-3.0) — disetujui Surya 2027-01-02 22:00 WITA.
    implementation("info.guardianproject:tor-android:0.4.9.18.1")
    implementation("com.termux.termux-app:terminal-view:0.118.0")
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    // Unit test JVM
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}

// v7.4: Python tertanam (Chaquopy, MIT; CPython PSF).
// Versi Python aplikasi mengikuti build machine: Chaquopy mewajibkan
// buildPython major.minor sama dengan versi aplikasi. VM lokal punya
// 3.12, runner GitHub hanya 3.14 (terbukti anotasi CI 30 Des 2026),
// jadi versi dideteksi dari binary yang benar-benar ada.
chaquopy {
    defaultConfig {
        val pythonVersions = listOf("3.12", "3.14", "3.13", "3.11")
        val detectedVersion = pythonVersions.firstOrNull { v ->
            listOf("/usr/bin/python$v", "/usr/local/bin/python$v").any { file(it).exists() }
        } ?: "3.12"
        version = detectedVersion
        buildPython = listOf(
            listOf("/usr/bin/python$detectedVersion", "/usr/local/bin/python$detectedVersion")
                .firstOrNull { file(it).exists() } ?: "python$detectedVersion"
        )
    }
}
