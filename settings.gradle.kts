pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "hermes-compose"
include(":app")

// DIAG-CI sementara: cetak lingkungan runner sebagai anotasi.
run {
    val sdk = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT") ?: "none"
    val platforms = java.io.File(sdk, "platforms").list()?.sorted()?.joinToString(",") ?: "none"
    val py = listOf("/usr/bin/python3.12", "/usr/local/bin/python3.12", "/usr/bin/python3", "/usr/bin/python3.13", "/usr/bin/python3.14")
        .joinToString(",") { "$it=${java.io.File(it).exists()}" }
    println("::error::DIAG-CI sdk=$sdk platforms=$platforms python=$py java=${System.getProperty("java.version")}")
}
