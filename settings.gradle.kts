pluginManagement {
    repositories {
        google()
        // Google's mirror of Maven Central first: the shared CI runners are often rate limited (429) by the central one.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's mirror of Maven Central first: the shared CI runners are often rate limited (429) by the central one.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "WoodlandWeaveRun"
include(":app")
