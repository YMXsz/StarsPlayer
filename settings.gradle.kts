pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Faster Maven Central downloads on this project; keep the official source as a fallback.
        maven {
            name = "AliyunMavenCentral"
            url = uri("https://maven.aliyun.com/repository/central")
        }
        mavenCentral()
    }
}

rootProject.name = "Stars Player"
include(":app")
include(":lyrics")
val lyricEngine = providers.gradleProperty("stars.lyricsEngine").orElse("legacy").get()
require(lyricEngine in setOf("legacy", "upstream")) { "stars.lyricsEngine must be legacy or upstream" }
project(":lyrics").projectDir = file(if (lyricEngine == "upstream") "third_party/lyrickt-upstream-trial/lyrics" else "third_party/lyrickt/lyrics")

include(":glasmioUi")
include(":glasmioIcons")

include(":glasmioGlass")
include(":glasmioScaffold")
