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
        maven("https://sdk.sabera.glass/maven")
    }
    versionCatalogs {
        create("libs") { from(files("../../shared/gradle/libs.versions.toml")) }
    }
}

rootProject.name = "twin-operator"
include(":app")
apply(from = "../../shared/gradle/shared-modules.settings.gradle.kts")
