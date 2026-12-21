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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        val localMirror = file("/Users/ar/.gemini/antigravity/scratch/toolchains/local-maven")
        if (localMirror.exists()) {
            maven { url = localMirror.toURI() }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "RAVA-Android"

include(
    ":app",
    ":core-protocol",
    ":core-compatibility",
    ":core-security",
    ":core-audio",
    ":core-telecom",
    ":core-transport",
    ":core-messaging",
    ":core-data"
)
