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
        // Robolectric 原生图形运行时体积较大，优先走 Google 的 Maven Central 镜像
        maven("https://maven-central.storage-download.googleapis.com/maven2") {
            content { includeGroupByRegex("org\\.robolectric.*") }
        }
        google()
        mavenCentral()
    }
}
rootProject.name = "SudokuPro"
include(":app")
