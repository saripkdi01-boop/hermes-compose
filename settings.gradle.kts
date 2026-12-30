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


gradle.buildFinished {
    failure?.let { f ->
        var msg = f.message ?: f.toString()
        var cause = f.cause
        while (cause != null) { msg += " | CAUSE: " + (cause.message ?: cause.toString()); cause = cause.cause }
        println("::error title=DIAG-CI::" + msg.replace("\n", " ").take(900))
    }
}
