// Darb Widgets: its own Gradle build, apart from Darb (the launcher in ../app). Built with the
// repository's wrapper: ./gradlew -p widgets ...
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

rootProject.name = "DarbWidgets"
include(":app")
